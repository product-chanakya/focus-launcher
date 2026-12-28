package app.focushome

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingWorkPolicy
import app.focushome.data.AppInfo
import app.focushome.data.Apps
import app.focushome.data.DayUsage
import app.focushome.data.FocusSettings
import app.focushome.data.HeldIntents
import app.focushome.data.Usage
import app.focushome.work.Digest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class AccessState(
    val usage: Boolean = false,
    val listener: Boolean = false,
    val home: Boolean = false,
    val notifications: Boolean = true,
    val battery: Boolean = false,
)

fun startOfToday(): Long =
    LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FocusApp
    private val dao = app.db.dao()
    private val dayStart = MutableStateFlow(startOfToday())

    val settings: StateFlow<FocusSettings> =
        app.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, FocusSettings())
    val apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val today = MutableStateFlow(DayUsage.empty(LocalDate.now()))
    val week = MutableStateFlow<List<DayUsage>>(emptyList())
    val access = MutableStateFlow(AccessState())
    val held = dao.pending().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val pausesToday = dayStart.flatMapLatest { dao.pausesSince(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val turnedBackToday = dayStart.flatMapLatest { dao.turnedBackSince(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    /** Called every time the home screen comes back into view. */
    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            dayStart.value = startOfToday()
            access.value = readAccess(app)
            apps.value = Apps.launchable(app)
            today.value = Usage.forDay(app, LocalDate.now(), Apps.homePackages(app))
        }
    }

    fun refreshWeek() {
        viewModelScope.launch(Dispatchers.IO) {
            val excluded = Apps.homePackages(app)
            val now = LocalDate.now()
            week.value = (6 downTo 0).map { Usage.forDay(app, now.minusDays(it.toLong()), excluded) }
        }
    }

    fun update(change: (FocusSettings) -> FocusSettings) {
        viewModelScope.launch { app.prefs.update(change) }
    }

    fun setDigestTimes(times: List<Int>) {
        viewModelScope.launch {
            app.prefs.update { it.copy(digestTimes = times) }
            Digest.scheduleNext(app, times, ExistingWorkPolicy.REPLACE)
        }
    }

    fun markDigestRead() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.markAllShown()
            HeldIntents.clear()
        }
    }

    private fun readAccess(ctx: Context): AccessState {
        val roles = ctx.getSystemService(RoleManager::class.java)
        val power = ctx.getSystemService(PowerManager::class.java)
        return AccessState(
            usage = Usage.hasAccess(ctx),
            listener = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName),
            home = roles?.isRoleHeld(RoleManager.ROLE_HOME) == true,
            notifications = Build.VERSION.SDK_INT < 33 ||
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            battery = power.isIgnoringBatteryOptimizations(ctx.packageName),
        )
    }
}
