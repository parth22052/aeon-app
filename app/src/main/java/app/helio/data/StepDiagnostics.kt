package app.helio.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val ZEPP_PACKAGE = "com.huami.watch.hmwatchmanager"

internal sealed interface StepCheck {
    object NoAccess : StepCheck
    object Unavailable : StepCheck
    object Failed : StepCheck
    data class Result(
        val source: String?,
        val raw: RawSteps?,
        val total: Long?,
        val aggregateFailed: Boolean,
    ) : StepCheck {
        fun difference(saved: Int?, savedSource: String?): Long? =
            if (saved != null && source != null && source == savedSource) total?.minus(saved) else null
    }
}

// Keep Zepp visible even if Aeon's last successful sync used a different source.
internal fun diagnosticSource(providers: Map<String, RawSteps>, saved: String?): String? = when {
    ZEPP_PACKAGE in providers -> ZEPP_PACKAGE
    saved != null && saved in providers -> saved
    else -> Origins.pick(providers.mapValues { it.value.records }) ?: saved
}

/** A fresh, read-only snapshot. Never log records, persist a second copy or trigger a sync. */
internal suspend fun checkSteps(context: Context, date: LocalDate, savedSource: String?): StepCheck =
    withContext(Dispatchers.IO) {
        try {
            if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
                return@withContext StepCheck.Unavailable
            val hc = HealthConnectClient.getOrCreate(context)
            val permission = HealthPermission.getReadPermission(StepsRecord::class)
            if (permission !in hc.permissionController.getGrantedPermissions())
                return@withContext StepCheck.NoAccess

            val zone = ZoneId.systemDefault()
            // Include records beginning the previous day that run past local midnight.
            val range = TimeRangeFilter.between(date.minusDays(1).atStartOfDay(), date.plusDays(1).atStartOfDay())
            val records = mutableListOf<StepInterval>()
            var token: String? = null
            do {
                // A failed page invalidates the comparison. Never show a partial total.
                val page = hc.readRecords(ReadRecordsRequest(
                    recordType = StepsRecord::class, timeRangeFilter = range, pageToken = token,
                ))
                page.records.mapTo(records) { it.asStepInterval() }
                token = page.pageToken
            } while (!token.isNullOrEmpty())
            val providers = rawStepDays(records, date, date, zone)[date].orEmpty()
            val source = diagnosticSource(providers, savedSource)
                ?: return@withContext StepCheck.Result(null, null, null, false)
            val totals = stepTotals(hc, source, date, date)
            StepCheck.Result(source, providers[source], totals?.get(date), totals == null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            StepCheck.NoAccess
        } catch (_: Exception) {
            StepCheck.Failed
        }
    }
