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

private val IkyaLightColorScheme = lightColorScheme(
    primary = IkyaTealPrimary,
    onPrimary = Color.White,
    primaryContainer = IkyaTealContainer,
    onPrimaryContainer = IkyaOnTealContainer,
    secondary = IkyaTerracottaSecondary,
    onSecondary = Color.White,
    secondaryContainer = IkyaTerracottaContainer,
    onSecondaryContainer = IkyaOnTerracottaContainer,
    tertiary = IkyaSageTertiary,
    onTertiary = Color.White,
    tertiaryContainer = IkyaSageContainer,
    onTertiaryContainer = IkyaOnSageContainer,
    background = IkyaLightBackground,
    onBackground = IkyaLightOnBackground,
    surface = IkyaLightSurface,
    onSurface = IkyaLightOnSurface,
    surfaceVariant = IkyaLightSurfaceVariant,
    onSurfaceVariant = IkyaLightOnSurfaceVariant,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = IkyaLightSurfaceContainer,
    surfaceContainer = IkyaLightSurfaceVariant,
    outline = IkyaLightOutline,
    outlineVariant = IkyaLightOutlineVariant,
    error = IkyaErrorLight,
    errorContainer = IkyaErrorContainerLight
)

private val IkyaDarkColorScheme = darkColorScheme(
    primary = IkyaAquaPrimaryDark,
    onPrimary = Color(0xFF04262E),
    primaryContainer = IkyaAquaContainerDark,
    onPrimaryContainer = IkyaOnAquaContainerDark,
    secondary = IkyaCoralSecondaryDark,
    onSecondary = Color(0xFF3A1507),
    secondaryContainer = IkyaCoralContainerDark,
    onSecondaryContainer = IkyaOnCoralContainerDark,
    tertiary = IkyaMintTertiaryDark,
    onTertiary = Color(0xFF062C1B),
    tertiaryContainer = IkyaMintContainerDark,
    onTertiaryContainer = IkyaOnMintContainerDark,
    background = IkyaDarkBackground,
    onBackground = IkyaDarkOnBackground,
    surface = IkyaDarkSurface,
    onSurface = IkyaDarkOnSurface,
    surfaceVariant = IkyaDarkSurfaceVariant,
    onSurfaceVariant = IkyaDarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0C0E12),
    surfaceContainerLow = IkyaDarkSurface,
    surfaceContainer = IkyaDarkSurfaceContainer,
    outline = IkyaDarkOutline,
    outlineVariant = IkyaDarkOutlineVariant,
    error = IkyaErrorDark,
    errorContainer = IkyaErrorContainerDark
)

val IkyaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun IkyaOneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) IkyaDarkColorScheme else IkyaLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = IkyaTypography,
        shapes = IkyaShapes,
        content = content
    )
}
