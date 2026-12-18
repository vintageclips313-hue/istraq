package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.util.Calendar

private val LightEditorialScheme = lightColorScheme(
    primary = LightGoldPrimary,
    onPrimary = Color.White,
    primaryContainer = LightGoldSoft,
    onPrimaryContainer = LightGoldPrimary,
    secondary = EmeraldLightTheme,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceSoft,
    onSurfaceVariant = LightTextSecondary,
    outline = LightHairline,
    outlineVariant = LightHairline,
    error = CrimsonLightTheme,
    errorContainer = Color(0xFFFEE2E2),
)

private val DarkEditorialScheme = darkColorScheme(
    primary = DarkGoldPrimary,
    onPrimary = DarkBackground,
    primaryContainer = DarkGoldSoft,
    onPrimaryContainer = DarkGoldPrimary,
    secondary = EmeraldDarkTheme,
    onSecondary = DarkBackground,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceSoft,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkHairline,
    outlineVariant = DarkHairline,
    error = CrimsonDarkTheme,
    errorContainer = Color(0xFF2C1215),
)

private val EditorialShapes = Shapes(
    small = RoundedCornerShape(13.dp),
    medium = RoundedCornerShape(21.dp),
    large = RoundedCornerShape(26.dp),
)

fun isNighttimeByClock(): Boolean {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return hour !in 6..17
}

@Composable
fun IstraqTheme(
    darkTheme: Boolean = isNighttimeByClock(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkEditorialScheme else LightEditorialScheme,
        typography = IstraqTypography,
        shapes = EditorialShapes,
        content = content,
    )
}
