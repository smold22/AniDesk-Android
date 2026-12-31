package ru.anidesk.app.ui.seasonal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf

val LocalSeasonalDecorationsEnabled: ProvidableCompositionLocal<Boolean> =
    staticCompositionLocalOf { true }

@Composable
fun rememberSeasonalTheme(): SeasonalTheme {
    if (!LocalSeasonalDecorationsEnabled.current) return SeasonalTheme.NONE
    val nowMillis = System.currentTimeMillis()
    val dayIndex = nowMillis / MILLIS_PER_DAY
    return remember(dayIndex) { seasonalThemeAt(nowMillis) }
}

private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
