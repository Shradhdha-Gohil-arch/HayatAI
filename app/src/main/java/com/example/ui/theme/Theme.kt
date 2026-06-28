package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Let's declare standard helper values if needed
val InversePrimaryLight = Color(0xFFB2C5FF)
val InverseSurfaceLight = Color(0xFF2E3132)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    inversePrimary = InversePrimaryLight, // Wait, did we define InversePrimaryLight? Let's check Color.kt, we can map to PrimaryLight or standard Inverse
    inverseSurface = InverseSurfaceLight, // Same, we can use the ones from our system, or standard colors
)

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
)

private val GloomySolarColorScheme = darkColorScheme(
    primary = PrimaryGloomy,
    onPrimary = OnPrimaryGloomy,
    primaryContainer = PrimaryContainerGloomy,
    onPrimaryContainer = OnPrimaryContainerGloomy,
    secondary = SecondaryGloomy,
    onSecondary = OnSecondaryGloomy,
    secondaryContainer = SecondaryContainerGloomy,
    onSecondaryContainer = OnSecondaryContainerGloomy,
    tertiary = TertiaryGloomy,
    onTertiary = OnTertiaryGloomy,
    tertiaryContainer = TertiaryContainerGloomy,
    onTertiaryContainer = OnTertiaryContainerGloomy,
    error = ErrorGloomy,
    onError = OnErrorGloomy,
    errorContainer = ErrorContainerGloomy,
    onErrorContainer = OnErrorContainerGloomy,
    background = BackgroundGloomy,
    onBackground = OnBackgroundGloomy,
    surface = SurfaceGloomy,
    onSurface = OnSurfaceGloomy,
    surfaceVariant = SurfaceVariantGloomy,
    onSurfaceVariant = OnSurfaceVariantGloomy,
    outline = OutlineGloomy,
)

@Composable
fun MyApplicationTheme(
    themeSetting: String = "System",
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (themeSetting) {
        "Gloomy Solar" -> GloomySolarColorScheme
        "Light" -> LightColorScheme
        "Dark" -> DarkColorScheme
        else -> if (darkTheme) DarkColorScheme else LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
