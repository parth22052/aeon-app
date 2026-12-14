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
    internal val pictures = ProfilePictures(app, viewModelScope)

    /** null = still loading the first emission. */
    val days: StateFlow<List<DailyMetrics>?> = dao.recent(200).map<List<DailyMetrics>, List<DailyMetrics>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val status: StateFlow<SyncStatus?> = dao.status().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Recent workouts, newest first. Empty is a real answer: Zepp wrote no sessions to Health Connect. */
    val sessions: StateFlow<List<ExerciseSession>?> = dao.recentSessions(20)
        .map<List<ExerciseSession>, List<ExerciseSession>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun heartOn(day: String) = dao.heartOn(day)
    fun oxygenOn(day: String) = dao.oxygenOn(day)

    private val store = ProfileStore(app)
    val profile = MutableStateFlow(store.load())
    fun birthYear() = store.birthYear()

    /** Saves the profile and re-syncs so strain uses the new max HR and sex. */
    fun saveProfile(birthYear: Int, male: Boolean, maxHr: Int?, sleepNeedMin: Int) {
        store.save(birthYear, male, maxHr, sleepNeedMin); profile.value = store.load(); syncNow()
    }

    fun syncNow() { SyncWorker.syncNow(getApplication()) }
}
