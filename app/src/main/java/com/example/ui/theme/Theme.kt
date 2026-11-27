package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class TradingColors(
    val up: Color,
    val down: Color,
    val line: Color,
    val muted: Color,
    val card: Color,
    val bg: Color,
    val brand: Color,
    val warning: Color
)

val LocalTradingColors = staticCompositionLocalOf {
    TradingColors(
        up = LightUp,
        down = LightDown,
        line = LightLine,
        muted = LightMuted,
        card = LightCard,
        bg = LightBg,
        brand = BrandPurple,
        warning = WarningAmber
    )
}

private val LightColorScheme = lightColorScheme(
    primary = BrandPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE4FA),
    onPrimaryContainer = BrandPurpleDeep,
    secondary = BrandPurpleLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7DDF8),
    onSecondaryContainer = BrandPurpleDeep,
    tertiary = LightUp,
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightText,
    surface = LightCard,
    onSurface = LightText,
    surfaceVariant = Color(0xFFECEAF3),
    onSurfaceVariant = LightMuted,
    outline = LightLine,
    error = LightDown,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = BrandPurpleSoft,
    onPrimary = Color(0xFF1A0836),
    primaryContainer = BrandPurpleDeep,
    onPrimaryContainer = BrandPurpleGlow,
    secondary = BrandPurpleLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B1B4A),
    onSecondaryContainer = BrandPurpleGlow,
    tertiary = DarkUp,
    onTertiary = Color(0xFF002116),
    background = DarkBg,
    onBackground = DarkText,
    surface = DarkCard,
    onSurface = DarkText,
    surfaceVariant = DarkCardElevated,
    onSurfaceVariant = DarkMuted,
    outline = DarkLine,
    error = DarkDown,
    onError = Color(0xFF370606)
)

private val XakhilendraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

enum class ThemePreference { SYSTEM, LIGHT, DARK }

@Composable
fun XakhilendraTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val tradingColors = if (darkTheme) {
        TradingColors(
            up = DarkUp,
            down = DarkDown,
            line = DarkLine,
            muted = DarkMuted,
            card = DarkCard,
            bg = DarkBg,
            brand = BrandPurple,
            warning = WarningAmber
        )
    } else {
        TradingColors(
            up = LightUp,
            down = LightDown,
            line = LightLine,
            muted = LightMuted,
            card = LightCard,
            bg = LightBg,
            brand = BrandPurple,
            warning = WarningAmber
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalTradingColors provides tradingColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = XakhilendraTypography,
            shapes = XakhilendraShapes,
            content = content
        )
    }
}
