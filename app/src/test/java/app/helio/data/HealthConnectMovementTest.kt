package app.helio.data

import android.annotation.SuppressLint
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.response.ReadRecordsResponse
import androidx.health.connect.client.units.Length
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.ZoneOffset.UTC
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Exercise the actual reader. Only the Android service and Room storage are substituted. */
class HealthConnectMovementTest {
    private val phone = "com.google.android.apps.fitness"
    private val metadata = Metadata(dataOrigin = DataOrigin(phone))
    private val requests = mutableListOf<ReadRecordsRequest<*>>()
    private var failSteps = false
    private var failSecondDistancePage = false
    private var emptyDistance = false

    // Use the requested day so the fixture also works across midnight. A separate vital
    // makes the day writable even when there are no fresh movement records.
    @SuppressLint("RestrictedApi")
    private fun read(request: ReadRecordsRequest<*>): ReadRecordsResponse<out Record> {
        requests += request
        val start = requireNotNull(request.timeRangeFilter.localStartTime).toInstant(UTC)
        val middle = start.plusSeconds(600)
        val end = middle.plusSeconds(600)
        return when (request.recordType) {
            RestingHeartRateRecord::class -> ReadRecordsResponse(
                listOf(RestingHeartRateRecord(middle, UTC, 55L, metadata)), null)
            StepsRecord::class -> {
                if (failSteps) throw IOException("steps unavailable")
                ReadRecordsResponse(listOf(StepsRecord(start, UTC, end, UTC, 895L, metadata)), null)
            }
            DistanceRecord::class -> when {
                emptyDistance -> ReadRecordsResponse(emptyList<DistanceRecord>(), null)
                request.pageToken == null -> ReadRecordsResponse(
                    listOf(DistanceRecord(start, UTC, middle, UTC, Length.meters(300.25), metadata)), "second")
                request.pageToken != "second" -> throw AssertionError("Unexpected distance cursor")
                failSecondDistancePage -> throw IOException("second distance page failed")
                else -> ReadRecordsResponse(
                    listOf(DistanceRecord(middle, UTC, end, UTC, Length.meters(499.75), metadata)), null)
            }
            else -> ReadRecordsResponse(emptyList<Record>(), null)
        }
    }

    private val client = Proxy.newProxyInstance(
        HealthConnectClient::class.java.classLoader, arrayOf(HealthConnectClient::class.java),
    ) { _, method, args ->
        when (method.name) {
            "readRecords" -> read(args[0] as ReadRecordsRequest<*>)
            "aggregateGroupByPeriod" -> emptyList<Any>() // exercise the interval fallback
            else -> throw AssertionError("Unexpected client call: ${method.name}")
        }
    } as HealthConnectClient
    private val reader = HealthConnectReader({ client }, { true }, { emptySet() })

    private suspend fun refresh(): DailyMetrics {
        val source = object : DaysSource {
            override fun available() = reader.available()
            override suspend fun hasPermissions() = true
            override suspend fun readDays(days: Int) = reader.readDays(days, UTC)
        }
        val fetched = SyncRepository.fetch(source, 1)
        if (fetched is Fetch.Failed) throw fetched.error
        val rows = (fetched as Fetch.Found).rows
        val seed = DailyMetrics(rows.single().day, 60, null, null, 865, null, null, null,
            stepsSrc = phone, distanceM = 710.0, distanceOrigin = phone)
        val writes = mutableListOf<DailyMetrics>()
        reader.movementReads.save(rows, { listOf(seed) }, { writes.addAll(it) })
        return writes.single()
    }

    @Test fun failedStepsAndCompleteEmptyDistanceClearOnlyDistance() = runTest {
        failSteps = true
        emptyDistance = true
        val row = refresh()
        val request = requests.single { it.recordType == DistanceRecord::class }
        assertTrue(request.dataOriginFilter.isEmpty())
        assertEquals(MovementReads(ReadState.Failed, ReadState.Complete), reader.movementReads)
        assertEquals(55, row.restingHr)
        assertEquals(865, row.steps)
        assertEquals(phone, row.stepsSrc)
        assertNull(row.distanceM)
        assertNull(row.distanceOrigin)
    }

    @Test fun secondPageFailureThenRetryUpdatesReaderStateAndMappedValues() = runTest {
        failSecondDistancePage = true
        val partial = refresh()
        assertEquals(MovementReads(ReadState.Complete, ReadState.Failed), reader.movementReads)
        assertEquals(895, partial.steps)
        assertEquals(phone, partial.stepsSrc)
        assertEquals(710.0, partial.distanceM!!, 0.0)
        assertEquals(phone, partial.distanceOrigin)

        failSecondDistancePage = false
        val complete = refresh()
        assertEquals(MovementReads(ReadState.Complete, ReadState.Complete), reader.movementReads)
        assertEquals(800.0, complete.distanceM!!, 0.0)
        assertEquals(phone, complete.distanceOrigin)
        assertEquals(listOf(null, "second", null, "second"),
            requests.filter { it.recordType == DistanceRecord::class }.map { it.pageToken })
    }
}
