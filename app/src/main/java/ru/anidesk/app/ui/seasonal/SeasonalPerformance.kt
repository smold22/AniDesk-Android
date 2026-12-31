package ru.anidesk.app.ui.seasonal

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val MinOverlayTotalMemBytes = 1_610_612_736L

@Composable
fun rememberSeasonalOverlayEnabled(): Boolean {
    val context = LocalContext.current
    val animationsEnabled = remember(context.contentResolver) {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) != 0f
    }
    val powerSaveMode by rememberPowerSaveMode()
    val lowMemory = remember(context) {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val totalMem = ActivityManager.MemoryInfo()
            .also { activityManager?.getMemoryInfo(it) }
            .totalMem
        activityManager?.isLowRamDevice == true || (totalMem in 1 until MinOverlayTotalMemBytes)
    }
    return animationsEnabled && !powerSaveMode && !lowMemory
}

@Composable
private fun rememberPowerSaveMode(): State<Boolean> {
    val context = LocalContext.current
    val flow = remember(context) { PowerSaveModeSource.observe(context) }
    return flow.collectAsState()
}

private object PowerSaveModeSource {
    @Volatile
    private var state: StateFlow<Boolean>? = null

    fun observe(context: Context): StateFlow<Boolean> =
        state ?: synchronized(this) { state ?: register(context.applicationContext).also { state = it } }

    private fun register(appContext: Context): StateFlow<Boolean> {
        val powerManager = appContext.getSystemService(PowerManager::class.java)
        val flow = MutableStateFlow(powerManager?.isPowerSaveMode == true)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                flow.value = powerManager?.isPowerSaveMode == true
            }
        }
        appContext.registerReceiver(
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        )
        return flow.asStateFlow()
    }
}
