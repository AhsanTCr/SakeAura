package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val DarkColorScheme = darkColorScheme(
    primary = AuraSkyDark,
    onPrimary = SlateBgDark,
    secondary = AuraEmeraldDark,
    onSecondary = SlateBgDark,
    tertiary = AuraIndigo,
    background = SlateBgDark,
    onBackground = SlateInkDark,
    surface = SlateSurfaceDark,
    onSurface = SlateInkDark,
    surfaceVariant = SlateSurfaceVarDark,
    onSurfaceVariant = SlateInkMutedDark,
    error = ShieldRedDark
)

private val LightColorScheme = lightColorScheme(
    primary = AuraSkyLight,
    onPrimary = SlateSurfaceLight,
    secondary = AuraEmeraldLight,
    onSecondary = SlateSurfaceLight,
    tertiary = AuraIndigo,
    background = SlateBgLight,
    onBackground = SlateInkLight,
    surface = SlateSurfaceLight,
    onSurface = SlateInkLight,
    surfaceVariant = SlateSurfaceVarLight,
    onSurfaceVariant = SlateInkMutedLight,
    error = ShieldRedLight
)

val SakeAuraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp)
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
