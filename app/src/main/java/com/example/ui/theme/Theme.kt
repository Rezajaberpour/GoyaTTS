package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TurquoisePrimary,
    onPrimary = TurquoiseOnPrimary,
    primaryContainer = TurquoisePrimaryContainer,
    onPrimaryContainer = TurquoiseOnPrimaryContainer,
    secondary = SaffronSecondary,
    onSecondary = SaffronOnSecondary,
    secondaryContainer = SaffronSecondaryContainer,
    onSecondaryContainer = SaffronOnSecondaryContainer,
    tertiary = LapisTertiary,
    onTertiary = LapisOnTertiary,
    tertiaryContainer = LapisTertiaryContainer,
    onTertiaryContainer = LapisOnTertiaryContainer,
    background = IvoryBackground,
    onBackground = IvoryOnBackground,
    surface = IvorySurface,
    onSurface = IvoryOnSurface,
    surfaceVariant = IvorySurfaceVariant,
    onSurfaceVariant = IvoryOnSurfaceVariant,
    surfaceContainerLow = IvorySurfaceContainerLow,
    surfaceContainer = IvorySurfaceContainer,
    surfaceContainerHigh = IvorySurfaceContainerHigh,
    outline = IvoryOutline,
    outlineVariant = IvoryOutlineVariant,
    error = ErrorLight,
    errorContainer = ErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = NightTurquoisePrimary,
    onPrimary = NightTurquoiseOnPrimary,
    primaryContainer = NightTurquoisePrimaryContainer,
    onPrimaryContainer = NightTurquoiseOnPrimaryContainer,
    secondary = NightSaffronSecondary,
    onSecondary = NightSaffronOnSecondary,
    secondaryContainer = NightSaffronSecondaryContainer,
    onSecondaryContainer = NightSaffronOnSecondaryContainer,
    tertiary = NightLapisTertiary,
    onTertiary = NightLapisOnTertiary,
    tertiaryContainer = NightLapisTertiaryContainer,
    onTertiaryContainer = NightLapisOnTertiaryContainer,
    background = NightTealBackground,
    onBackground = NightTealOnBackground,
    surface = NightTealSurface,
    onSurface = NightTealOnSurface,
    surfaceVariant = NightTealSurfaceVariant,
    onSurfaceVariant = NightTealOnSurfaceVariant,
    surfaceContainerLow = NightTealSurfaceContainerLow,
    surfaceContainer = NightTealSurfaceContainer,
    surfaceContainerHigh = NightTealSurfaceContainerHigh,
    outline = NightTealOutline,
    outlineVariant = NightTealOutlineVariant,
    error = ErrorDark,
    errorContainer = ErrorContainerDark
)

private val HighContrastLightColorScheme = lightColorScheme(
    primary = HighContrastLightPrimary,
    onPrimary = Color.White,
    primaryContainer = HighContrastLightContainer,
    onPrimaryContainer = Color.Black,
    secondary = HighContrastLightSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE0B2),
    onSecondaryContainer = Color.Black,
    background = HighContrastLightSurface,
    onBackground = HighContrastLightOnSurface,
    surface = HighContrastLightSurface,
    onSurface = HighContrastLightOnSurface,
    surfaceVariant = Color(0xFFEBEBEB),
    onSurfaceVariant = Color.Black,
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFE3E3E3),
    outline = Color.Black,
    outlineVariant = Color(0xFF444444),
    error = Color(0xFF9E0000),
    errorContainer = Color(0xFFFFDAD6)
)

private val HighContrastDarkColorScheme = darkColorScheme(
    primary = HighContrastDarkPrimary,
    onPrimary = Color.Black,
    primaryContainer = HighContrastDarkContainer,
    onPrimaryContainer = Color.White,
    secondary = HighContrastDarkSecondary,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF4A3200),
    onSecondaryContainer = Color.White,
    background = HighContrastDarkSurface,
    onBackground = HighContrastDarkOnSurface,
    surface = HighContrastDarkSurface,
    onSurface = HighContrastDarkOnSurface,
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color.White,
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1F1F1F),
    outline = Color.White,
    outlineVariant = Color(0xFFBDBDBD),
    error = Color(0xFFFF897D),
    errorContainer = Color(0xFF690005)
)

val GoyaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun GoyaVoiceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    highContrast: Boolean = false,
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        highContrast && darkTheme -> HighContrastDarkColorScheme
        highContrast && !darkTheme -> HighContrastLightColorScheme
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = buildAppTypography(fontScale),
        shapes = GoyaShapes,
        content = content
    )
}
