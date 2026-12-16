package com.rrajath.expander.service

/** Paired ink colors retain contrast on both popup surfaces. No per-snippet storage needed. */
enum class SuggestionResultColor(val label: String, private val light: Long, private val dark: Long) {
    DEFAULT("Default", 0xFF0E0E0E, 0xFFEDEAE4),
    BLUE("Blue", 0xFF185ABD, 0xFF9CC5FF),
    TEAL("Teal", 0xFF006B63, 0xFF80DAD0),
    PURPLE("Purple", 0xFF7040AA, 0xFFD2B5FF),
    ROSE("Rose", 0xFFAD315E, 0xFFFFACCB),
    AMBER("Amber", 0xFF845000, 0xFFFFCE80),
    CUSTOM("Custom", 0xFF185ABD, 0xFF9CC5FF);

    fun argb(isDark: Boolean): Int = (if (isDark) dark else light).toInt()

    companion object {
        fun fromStored(value: String?) = entries.firstOrNull { it.name == value } ?: DEFAULT

        /** RGB only: transparent text is never accidentally saved. */
        fun parseHex(value: String): Int? {
            val raw = value.trim().removePrefix("#")
            if (raw.length != 3 && raw.length != 6) return null
            if (raw.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
            val expanded = if (raw.length == 3) raw.flatMap { listOf(it, it) }.joinToString("") else raw
            return expanded.toIntOrNull(16)?.or(0xFF000000.toInt())
        }

        fun formatHex(color: Int): String = "#%06X".format(java.util.Locale.ROOT, color and 0xFFFFFF)

        /** WCAG relative luminance of an opaque RGB color. */
        fun luminance(color: Int): Double {
            fun channel(shift: Int): Double {
                val c = ((color shr shift) and 0xFF) / 255.0
                return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }

        fun contrast(a: Int, b: Int): Double {
            val la = luminance(a)
            val lb = luminance(b)
            return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
        }

        /**
         * A custom color picked on a light theme can vanish on the dark popup (and the
         * reverse). Keep the hue but push it toward black or white until it is legible.
         */
        fun readable(ink: Int, surface: Int, minimum: Double = 4.5): Int {
            val opaque = ink or 0xFF000000.toInt()
            if (contrast(opaque, surface) >= minimum) return opaque
            val target = if (luminance(surface) > 0.4) 0 else 0xFFFFFF
            for (step in 1..20) {
                val t = step / 20.0
                fun mix(shift: Int): Int {
                    val from = (opaque shr shift) and 0xFF
                    val to = (target shr shift) and 0xFF
                    return (from + (to - from) * t).toInt().coerceIn(0, 255)
                }
                val mixed = 0xFF000000.toInt() or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
                if (contrast(mixed, surface) >= minimum) return mixed
            }
            return target or 0xFF000000.toInt()
        }
    }
}
