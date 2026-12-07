package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ZenixDarkColorScheme = darkColorScheme(
    primary = ZenixBlueDark,
    onPrimary = Color.White,
    primaryContainer = ZenixBlueContainerDark,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = ZenixCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF16324A),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = ZenixAmber,
    onTertiary = Color.White,
    tertiaryContainer = ZenixAmberContainerDark,
    onTertiaryContainer = Color(0xFFFDE68A),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = ZenixCrimson,
    onError = Color.White
)

private val ZenixLightColorScheme = lightColorScheme(
    primary = ZenixBlue,
    onPrimary = Color.White,
    primaryContainer = ZenixBlueContainerLight,
    onPrimaryContainer = Color(0xFF0F2D6B),
    secondary = ZenixCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = ZenixAmberRich,
    onTertiary = Color.White,
    tertiaryContainer = ZenixAmberContainerLight,
    onTertiaryContainer = Color(0xFF78350F),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = ZenixCrimson,
    onError = Color.White
)

val ZenixShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ZenixWeb2ApkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ZenixDarkColorScheme else ZenixLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ZenixTypography,
        shapes = ZenixShapes,
        content = content
    )
}
