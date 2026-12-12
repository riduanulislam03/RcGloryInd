package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val RcGloryDarkColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = BgBase,
    primaryContainer = GoldSoft,
    onPrimaryContainer = GoldPrimary,
    secondary = EmeraldGreen,
    onSecondary = BgBase,
    secondaryContainer = EmeraldSoft,
    onSecondaryContainer = EmeraldGreen,
    tertiary = SkyBlue,
    onTertiary = BgBase,
    tertiaryContainer = SkyBlueSoft,
    onTertiaryContainer = SkyBlue,
    background = BgBase,
    onBackground = TextPrimary,
    surface = BgCard,
    onSurface = TextPrimary,
    surfaceVariant = BgCardElev,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = BgBase,
    surfaceContainerLow = BgSurface,
    surfaceContainer = BgCard,
    surfaceContainerHigh = BgCardElev,
    surfaceContainerHighest = BgInset,
    outline = BorderSubtle,
    outlineVariant = BorderStrong,
    error = CrimsonRed,
    onError = TextPrimary,
    errorContainer = CrimsonSoft,
    onErrorContainer = CrimsonRed
)

val RcGloryShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun RcGloryTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = RcGloryDarkColorScheme,
        typography = RcGloryTypography,
        shapes = RcGloryShapes,
        content = content
    )
}
