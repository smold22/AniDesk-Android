package ru.anidesk.app.ui.seasonal

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.seasonalAvatarDecor(): Modifier {
    val theme = rememberSeasonalTheme()
    return when (theme) {
        SeasonalTheme.HALLOWEEN -> drawWithContent {
            drawContent()
            drawWitchHat(size.minDimension)
        }
        SeasonalTheme.NEW_YEAR -> drawWithContent {
            drawContent()
            drawSnowCap(capHeight = 4.dp.toPx())
        }
        SeasonalTheme.NONE -> this
    }
}
