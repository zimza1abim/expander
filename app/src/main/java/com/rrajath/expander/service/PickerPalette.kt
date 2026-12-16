package com.rrajath.expander.service

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.graphics.Typeface

/**
 * "Bone & Ink" colors for the suggestion popup, matching the app theme:
 * neutral paper/black surfaces, one Bloom accent, pastel number tiles.
 */
internal class PickerPalette(val dark: Boolean) {
    val text = if (dark) 0xFFEDEAE4.toInt() else 0xFF0E0E0E.toInt()
    val muted = if (dark) 0xFF9B968E.toInt() else 0xFF6E6961.toInt()
    val surfaceTop = if (dark) 0xFF1B1B1B.toInt() else 0xFFFBFAF7.toInt()
    val surfaceBottom = if (dark) 0xFF111111.toInt() else 0xFFF1EDE6.toInt()
    val edge = if (dark) 0xFF333333.toInt() else 0xFFD8D2C8.toInt()
    val card = if (dark) 0xFF1F1F1F.toInt() else 0xFFFFFFFF.toInt()
    val cardLine = if (dark) 0xFF2E2E2E.toInt() else 0xFFE3DED5.toInt()
    val bloom = if (dark) 0xFFFF8FB1.toInt() else 0xFFFF4F87.toInt()
    val onBloom = if (dark) 0xFF0B0B0B.toInt() else 0xFFFFFFFF.toInt()
    /** Selected chip: solid ink on light, solid bone on dark. */
    val solid = text
    val onSolid = if (dark) 0xFF0B0B0B.toInt() else 0xFFF8F6F2.toInt()
    val ripple = if (dark) 0x33FFFFFF else 0x220E0E0E
    val tones = intArrayOf(0xFFFFB3C8.toInt(), 0xFFFFE07A.toInt(), 0xFFA8E6C8.toInt(),
        0xFFA9D8FF.toInt(), 0xFFFFC59E.toInt(), 0xFFD5C2FF.toInt())
    val onTone = 0xFF0E0E0E.toInt()

    fun tone(number: String, fallbackIndex: Int): Int =
        tones[((number.toIntOrNull() ?: (fallbackIndex + 1)) - 1).mod(tones.size)]

    /** Paints the part of [trigger] the user already typed in the accent color. */
    fun trigger(trigger: String, token: String, color: Int = muted, scale: Float = 1f): CharSequence {
        val out = SpannableStringBuilder(trigger)
        val typed = if (token.isNotEmpty() && trigger.startsWith(token, ignoreCase = true)) token.length else 0
        out.setSpan(ForegroundColorSpan(color), typed, trigger.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (typed > 0) {
            out.setSpan(ForegroundColorSpan(bloom), 0, typed, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(StyleSpan(Typeface.BOLD), 0, typed, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (scale != 1f) out.setSpan(RelativeSizeSpan(scale), 0, trigger.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }

    companion object {
        /**
         * What the user will actually get: placeholders such as {{date}} are resolved,
         * line breaks folded, and the work bounded even for very large snippets.
         */
        fun preview(expansion: String, limit: Int = 320): String {
            val head = expansion.take(limit + 80)
            val resolved = if ("{{" in head) SnippetProcessor.process(head) else head
            val out = StringBuilder(minOf(resolved.length, limit + 1))
            var pendingSpace = false
            for (char in resolved) {
                if (char.isWhitespace()) { pendingSpace = out.isNotEmpty(); continue }
                if (out.length >= limit) { out.append('…'); break }
                if (pendingSpace) out.append(' ')
                pendingSpace = false
                out.append(char)
            }
            return out.toString()
        }
    }
}
