package app.helio.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.helio.data.*
import app.helio.sync.SyncWorker
import kotlinx.coroutines.flow.*

/** Holds what the screens read (Room only) and the sync trigger. */
class AeonViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDb.get(app).dao()
    val reader = HealthConnectReader(app)

    /** null = still loading the first emission. */
    val days: StateFlow<List<DailyMetrics>?> = dao.recent(200).map<List<DailyMetrics>, List<DailyMetrics>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val status: StateFlow<SyncStatus?> = dao.status().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun syncNow() { SyncWorker.syncNow(getApplication()) }
}
