package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.util.Calendar

@Immutable
data class IstraqSemanticColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val gold: Color,
    val goldHover: Color,
    val goldSoft: Color,
    val goldBorder: Color,
    val success: Color,
    val successSoft: Color,
    val successBorder: Color,
    val error: Color,
    val errorSoft: Color,
    val errorBorder: Color,
    val warning: Color,
    val warningSoft: Color,
    val warningBorder: Color,
    val info: Color,
    val infoSoft: Color,
    val infoBorder: Color,
    val onGold: Color,
)

private val LightSemanticColors = IstraqSemanticColors(
    isDark = false,
    background = LightBackground,
    surface = LightSurface,
    surfaceElevated = LightSurfaceElevated,
    surfaceSoft = LightSurfaceSoft,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textMuted = LightTextMuted,
    hairline = LightHairline,
    hairlineStrong = LightHairlineStrong,
    gold = LightGoldPrimary,
    goldHover = LightGoldHover,
    goldSoft = LightGoldSoft,
    goldBorder = LightGoldBorder,
    success = EmeraldLightTheme,
    successSoft = EmeraldLightSoft,
    successBorder = EmeraldLightBorder,
    error = CrimsonLightTheme,
    errorSoft = CrimsonLightSoft,
    errorBorder = CrimsonLightBorder,
    warning = AmberLightTheme,
    warningSoft = AmberLightSoft,
    warningBorder = AmberLightBorder,
    info = InfoLightTheme,
    infoSoft = InfoLightSoft,
    infoBorder = InfoLightBorder,
    onGold = Color.White,
)

private val DarkSemanticColors = IstraqSemanticColors(
    isDark = true,
    background = DarkBackground,
    surface = DarkSurface,
    surfaceElevated = DarkSurfaceElevated,
    surfaceSoft = DarkSurfaceSoft,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    textMuted = DarkTextMuted,
    hairline = DarkHairline,
    hairlineStrong = DarkHairlineStrong,
    gold = DarkGoldPrimary,
    goldHover = DarkGoldHover,
    goldSoft = DarkGoldSoft,
    goldBorder = DarkGoldBorder,
    success = EmeraldDarkTheme,
    successSoft = EmeraldDarkSoft,
    successBorder = EmeraldDarkBorder,
    error = CrimsonDarkTheme,
    errorSoft = CrimsonDarkSoft,
    errorBorder = CrimsonDarkBorder,
    warning = AmberDarkTheme,
    warningSoft = AmberDarkSoft,
    warningBorder = AmberDarkBorder,
    info = InfoDarkTheme,
    infoSoft = InfoDarkSoft,
    infoBorder = InfoDarkBorder,
    onGold = DarkBackground,
)

val LocalIstraqColors = staticCompositionLocalOf { DarkSemanticColors }

object IstraqSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val section = 28.dp
    val screenHorizontal = 20.dp
    val touchTarget = 48.dp
    val maxContentWidth = 580.dp
}

object IstraqRadius {
    val chip = 10.dp
    val control = 14.dp
    val card = 18.dp
    val sheet = 26.dp
    val pill = 999.dp
}

private val LightEditorialScheme = lightColorScheme(
    primary = LightGoldPrimary,
    onPrimary = Color.White,
    primaryContainer = LightGoldSoft,
    onPrimaryContainer = LightGoldPrimary,
    secondary = EmeraldLightTheme,
    onSecondary = Color.White,
    secondaryContainer = EmeraldLightSoft,
    onSecondaryContainer = EmeraldLightTheme,
    tertiary = InfoLightTheme,
    onTertiary = Color.White,
    tertiaryContainer = InfoLightSoft,
    onTertiaryContainer = InfoLightTheme,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceSoft,
    onSurfaceVariant = LightTextSecondary,
    outline = LightHairline,
    outlineVariant = LightHairlineStrong,
    error = CrimsonLightTheme,
    onError = Color.White,
    errorContainer = CrimsonLightSoft,
    onErrorContainer = CrimsonLightTheme,
)

private val DarkEditorialScheme = darkColorScheme(
    primary = DarkGoldPrimary,
    onPrimary = DarkBackground,
    primaryContainer = DarkGoldSoft,
    onPrimaryContainer = DarkGoldPrimary,
    secondary = EmeraldDarkTheme,
    onSecondary = DarkBackground,
    secondaryContainer = EmeraldDarkSoft,
    onSecondaryContainer = EmeraldDarkTheme,
    tertiary = InfoDarkTheme,
    onTertiary = DarkBackground,
    tertiaryContainer = InfoDarkSoft,
    onTertiaryContainer = InfoDarkTheme,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceSoft,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkHairline,
    outlineVariant = DarkHairlineStrong,
    error = CrimsonDarkTheme,
    onError = DarkBackground,
    errorContainer = CrimsonDarkSoft,
    onErrorContainer = CrimsonDarkTheme,
)

private val EditorialShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

fun isNighttimeByClock(): Boolean {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return hour !in 6..17
}

object IstraqTheme {
    val colors: IstraqSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalIstraqColors.current
}

@Composable
fun IstraqTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors
    val scheme = if (darkTheme) DarkEditorialScheme else LightEditorialScheme

    CompositionLocalProvider(LocalIstraqColors provides semanticColors) {
        MaterialTheme(
            colorScheme = scheme,
            typography = IstraqTypography,
            shapes = EditorialShapes,
            content = content,
        )
    }
}
