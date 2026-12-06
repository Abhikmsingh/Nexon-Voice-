package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NexonDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = OnElectricCyan,
    primaryContainer = ElectricCyanContainer,
    onPrimaryContainer = OnElectricCyanContainer,
    secondary = BioTeal,
    onSecondary = OnBioTeal,
    secondaryContainer = BioTealContainer,
    onSecondaryContainer = OnBioTealContainer,
    tertiary = PulseCobalt,
    onTertiary = OnPulseCobalt,
    tertiaryContainer = PulseCobaltContainer,
    onTertiaryContainer = OnPulseCobaltContainer,
    background = ObsidianBg,
    onBackground = ObsidianTextPrimary,
    surface = ObsidianSurface,
    onSurface = ObsidianTextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianTextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = CoralError,
    onError = OnCoralError,
    errorContainer = CoralErrorContainer,
    onErrorContainer = OnCoralErrorContainer
)

private val NexonLightColorScheme = lightColorScheme(
    primary = DeepCyanLight,
    onPrimary = OnDeepCyanLight,
    primaryContainer = DeepCyanLightContainer,
    onPrimaryContainer = OnDeepCyanLightContainer,
    secondary = DeepTealLight,
    onSecondary = OnDeepTealLight,
    secondaryContainer = DeepTealLightContainer,
    onSecondaryContainer = OnDeepTealLightContainer,
    tertiary = DeepCobaltLight,
    onTertiary = OnDeepCobaltLight,
    tertiaryContainer = DeepCobaltLightContainer,
    onTertiaryContainer = OnDeepCobaltLightContainer,
    background = NordicBg,
    onBackground = NordicTextPrimary,
    surface = NordicSurface,
    onSurface = NordicTextPrimary,
    surfaceVariant = NordicSurfaceVariant,
    onSurfaceVariant = NordicTextSecondary,
    surfaceContainerLowest = NordicSurface,
    surfaceContainerLow = NordicBg,
    surfaceContainer = NordicSurfaceVariant,
    surfaceContainerHigh = NordicSurfaceHigh,
    surfaceContainerHighest = NordicSurfaceHigh,
    outline = NordicOutline,
    outlineVariant = NordicSurfaceVariant,
    error = LightError,
    onError = OnLightError,
    errorContainer = LightErrorContainer,
    onErrorContainer = OnLightErrorContainer
)

val NexonShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

@Composable
fun NexonTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) NexonDarkColorScheme else NexonLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexonTypography,
        shapes = NexonShapes,
        content = content
    )
}
