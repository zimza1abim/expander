package com.rrajath.expander.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * "Bone & Ink": a quiet monochrome base (raw paper, concrete, black ink) with exactly
 * one loud accent, Bloom, plus a small set of playful pastel tones used only for
 * numbers and badges. Everything else stays neutral.
 */

// Light
val Bone = Color(0xFFEFEBE4)
val Paper = Color(0xFFF8F6F2)
val Sand = Color(0xFFE3DED5)
val Ink = Color(0xFF0E0E0E)
val Graphite = Color(0xFF6E6961)
val Hairline = Color(0xFFD8D2C8)

// Dark
val Night = Color(0xFF0B0B0B)
val Coal = Color(0xFF151515)
val Ash = Color(0xFF222222)
val Fog = Color(0xFFEDEAE4)
val Smoke = Color(0xFF9B968E)
val NightLine = Color(0xFF2A2A2A)

// The one accent, and the "on" signal
val Bloom = Color(0xFFFF4F87)
val BloomNight = Color(0xFFFF8FB1)
val Mint = Color(0xFF2FA878)
val MintNight = Color(0xFF7EDDB0)
val Ember = Color(0xFFD23C2A)
val EmberNight = Color(0xFFFF8A7A)

/** Pastel tiles for numbers: the only place the palette gets loud. */
val Tones = listOf(
    Color(0xFFFFB3C8), Color(0xFFFFE07A), Color(0xFFA8E6C8),
    Color(0xFFA9D8FF), Color(0xFFFFC59E), Color(0xFFD5C2FF)
)
