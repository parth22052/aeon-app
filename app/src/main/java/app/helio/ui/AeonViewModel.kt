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

    private val store = ProfileStore(app)
    val profile = MutableStateFlow(store.load())
    fun birthYear() = store.birthYear()

    /** Saves the profile and re-syncs so strain uses the new max HR and sex. */
    fun saveProfile(birthYear: Int, male: Boolean, maxHr: Int?, sleepNeedMin: Int) {
        store.save(birthYear, male, maxHr, sleepNeedMin); profile.value = store.load(); syncNow()
    }

    fun syncNow() { SyncWorker.syncNow(getApplication()) }
}
