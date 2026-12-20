package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CobaltDark,
    onPrimary = SlateBgDark,
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = CobaltInkDark,
    secondary = EmeraldDark,
    onSecondary = SlateBgDark,
    secondaryContainer = EmeraldContainerDark,
    onSecondaryContainer = EmeraldInkDark,
    tertiary = VaultVioletDark,
    onTertiary = SlateBgDark,
    tertiaryContainer = VaultVioletContainerDark,
    onTertiaryContainer = Color(0xFFEDE9FE),
    background = SlateBgDark,
    onBackground = SlateInkDark,
    surface = SlateSurfaceDark,
    onSurface = SlateInkDark,
    surfaceVariant = SlateSurfaceVarDark,
    onSurfaceVariant = SlateInkMutedDark,
    outline = SlateOutlineDark,
    outlineVariant = SlateOutlineDark.copy(alpha = 0.7f),
    error = CrimsonAlertDark,
    onError = SlateBgDark,
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFECACA)
)

private val LightColorScheme = lightColorScheme(
    primary = CobaltLight,
    onPrimary = Color.White,
    primaryContainer = CobaltContainerLight,
    onPrimaryContainer = CobaltInkLight,
    secondary = EmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = EmeraldContainerLight,
    onSecondaryContainer = EmeraldInkLight,
    tertiary = VaultVioletLight,
    onTertiary = Color.White,
    tertiaryContainer = VaultVioletContainerLight,
    onTertiaryContainer = Color(0xFF2E1065),
    background = SlateBgLight,
    onBackground = SlateInkLight,
    surface = SlateSurfaceLight,
    onSurface = SlateInkLight,
    surfaceVariant = SlateSurfaceVarLight,
    onSurfaceVariant = SlateInkMutedLight,
    outline = SlateOutlineLight,
    outlineVariant = SlateOutlineLight.copy(alpha = 0.85f),
    error = CrimsonAlertLight,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val SakeAuraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun SakeAuraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SakeAuraTypography,
        shapes = SakeAuraShapes,
        content = content
    )
}
