package com.example.ui.theme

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
import com.example.data.findActivity

private val MKShopLightColorScheme = lightColorScheme(
    primary = Emerald600,
    onPrimary = WhitePure,
    primaryContainer = Emerald100,
    onPrimaryContainer = Emerald800,
    secondary = Emerald700,
    onSecondary = WhitePure,
    secondaryContainer = Emerald50,
    onSecondaryContainer = Emerald800,
    tertiary = GCashBlue,
    onTertiary = WhitePure,
    tertiaryContainer = GCashBlueLight,
    onTertiaryContainer = Slate900,
    background = WhitePure,
    onBackground = Slate900,
    surface = WhitePure,
    onSurface = Slate900,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = Slate500,
    surfaceContainerLowest = WhitePure,
    surfaceContainerLow = SurfaceOffWhite,
    surfaceContainer = SurfaceMuted,
    surfaceContainerHigh = Color(0xFFEAF0ED),
    outline = BorderSubtle,
    outlineVariant = Color(0xFFEFF3F1),
    error = Red600,
    onError = WhitePure,
    errorContainer = Red100,
    onErrorContainer = Color(0xFF7F1D1D)
)

private val MKShopDarkColorScheme = darkColorScheme(
    primary = Emerald500,
    onPrimary = Color(0xFF003824),
    primaryContainer = Emerald800,
    onPrimaryContainer = Emerald100,
    secondary = Emerald100,
    onSecondary = Emerald800,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = Emerald100,
    tertiary = GCashBlue,
    onTertiary = WhitePure,
    background = DarkBg,
    onBackground = Color(0xFFF1F5F9),
    surface = DarkSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Slate400,
    surfaceContainerLowest = DarkBg,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceVariant,
    outline = DarkBorder,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

val MKShopShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MKShopTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MKShopDarkColorScheme else MKShopLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MKShopTypography,
        shapes = MKShopShapes,
        content = content
    )
}
