package com.rrajath.expander.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val night = darkColorScheme(
    primary = Fog, onPrimary = Night,
    primaryContainer = Ash, onPrimaryContainer = Fog,
    secondary = MintNight, onSecondary = Night,
    secondaryContainer = Ash, onSecondaryContainer = Fog,
    tertiary = BloomNight, onTertiary = Night,
    background = Night, onBackground = Fog,
    surface = Coal, onSurface = Fog,
    surfaceVariant = Ash, onSurfaceVariant = Smoke,
    surfaceContainer = Coal, surfaceContainerHigh = Ash, surfaceContainerHighest = Ash,
    surfaceContainerLow = Coal, surfaceContainerLowest = Night,
    inverseSurface = Fog, inverseOnSurface = Night,
    outline = Smoke, outlineVariant = NightLine,
    error = EmberNight, onError = Night
)

private val day = lightColorScheme(
    primary = Ink, onPrimary = Paper,
    primaryContainer = Sand, onPrimaryContainer = Ink,
    secondary = Mint, onSecondary = Paper,
    secondaryContainer = Sand, onSecondaryContainer = Ink,
    tertiary = Bloom, onTertiary = Paper,
    background = Bone, onBackground = Ink,
    surface = Paper, onSurface = Ink,
    surfaceVariant = Sand, onSurfaceVariant = Graphite,
    surfaceContainer = Paper, surfaceContainerHigh = Paper, surfaceContainerHighest = Sand,
    surfaceContainerLow = Paper, surfaceContainerLowest = Paper,
    inverseSurface = Ink, inverseOnSurface = Paper,
    outline = Graphite, outlineVariant = Hairline,
    error = Ember, onError = Paper
)

/** Colors Material has no slot for. */
@Immutable
data class ExpanderAccents(val bloom: Color, val on: Color, val hairline: Color, val tones: List<Color>)

val LocalAccents = staticCompositionLocalOf {
    ExpanderAccents(Bloom, Mint, Hairline, Tones)
}

@Composable
fun ExpanderTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val accents = if (darkTheme) ExpanderAccents(BloomNight, MintNight, NightLine, Tones)
        else ExpanderAccents(Bloom, Mint, Hairline, Tones)
    CompositionLocalProvider(LocalAccents provides accents) {
        MaterialTheme(
            colorScheme = if (darkTheme) night else day,
            // Stark, nearly square surfaces. Only actions are pills.
            shapes = Shapes(
                extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp),
                extraLarge = RoundedCornerShape(20.dp)
            ),
            typography = Typography, content = content
        )
    }
}
