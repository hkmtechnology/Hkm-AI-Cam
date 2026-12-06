package com.hkmtech.luminaaicam.ui.theme

import android.os.Build
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LuminaDarkColorScheme = darkColorScheme(
    primary = LuminaCyan,
    onPrimary = Color(0xFF021622),
    primaryContainer = Color(0xFF0C3652),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = LuminaViolet,
    onSecondary = Color(0xFF1F0936),
    secondaryContainer = Color(0xFF3B1B5E),
    onSecondaryContainer = Color(0xFFE9D5FF),
    tertiary = LuminaAmber,
    onTertiary = Color(0xFF281800),
    background = ObsidianBg,
    onBackground = OnStudioPrimary,
    surface = StudioSurface,
    onSurface = OnStudioPrimary,
    surfaceVariant = StudioSurfaceVariant,
    onSurfaceVariant = OnStudioMuted,
    outline = StudioOutline,
    error = LuminaCoral,
    onError = Color.White
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LuminaAICameraTheme(
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context).copy(
            background = ObsidianBg,
            surface = StudioSurface
        )
    } else {
        LuminaDarkColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = LuminaTypography,
        content = content
    )
}
