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

    /** Recent workouts, newest first. Empty is a real answer: Zepp wrote no sessions to Health Connect. */
    val sessions: StateFlow<List<ExerciseSession>?> = dao.recentSessions(20)
        .map<List<ExerciseSession>, List<ExerciseSession>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Per-minute heart rate, newest day first. Empty is a real answer: no samples were read. */
    val hrSamples: StateFlow<List<HrSample>> = dao.recentHr()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Oxygen readings, newest day first. Empty is a real answer: Zepp sent none. */
    val spo2Samples: StateFlow<List<Spo2Sample>> = dao.recentSpo2()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val store = ProfileStore(app)
    val profile = MutableStateFlow(store.load())
    fun birthYear() = store.birthYear()

    /** Saves the profile and re-syncs so strain uses the new max HR and sex. */
    fun saveProfile(birthYear: Int, male: Boolean, maxHr: Int?, sleepNeedMin: Int) {
        store.save(birthYear, male, maxHr, sleepNeedMin); profile.value = store.load(); syncNow()
    }

    fun syncNow() { SyncWorker.syncNow(getApplication()) }
}
