package com.rrajath.expander.service

import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rrajath.expander.data.Snippet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityRecord
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h900dp")
class MinimumLengthTest {
    @Test fun singleSymbolNeverOpensMenu() {
        val controller = Robolectric.buildService(TextExpansionService::class.java).create()
        val service = controller.get()
        TextExpansionService.setPartialSuggestionsEnabled(service, true)
        TextExpansionService.setPartialSuggestionsMinLength(service, 2)
        TextExpansionService.setPartialSuggestionsMaxResults(service, 10)
        val overlay = service.javaClass.getDeclaredField("suggestionOverlay").apply { isAccessible = true }
            .get(service) as SnippetSuggestionOverlay
        val rows = SnippetSuggestionMatcher.ranked(listOf("#1", "#2", "#43", "#43523").map { Snippet(trigger = it, expansion = "x$it") })
        service.javaClass.getDeclaredField("rankedSuggestions").apply { isAccessible = true }.set(service, rows)
        fun send(value: String, before: String, idle: Boolean = true) {
            val node = AccessibilityNodeInfo().apply {
                isEditable = true; isFocused = true; isVisibleToUser = true
                text = value
                setTextSelection(value.length, value.length)
                setBoundsInScreen(Rect(30, 120, 360, 160))
            }
            val event = AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED).apply {
                text.add(value); beforeText = before
                fromIndex = before.length.coerceAtMost(value.length); removedCount = 0
                addedCount = value.length - before.length
            }
            Shadow.extract<ShadowAccessibilityRecord>(event).setSourceNode(node)
            service.onAccessibilityEvent(event)
            // Robolectric nodes cannot refresh, so the delayed re-check always closes the
            // menu. Negative cases idle (nothing may open late); the positive case does not.
            if (idle) shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
        }
        try {
            send("#", "", idle = false)
            assertFalse("# alone", overlay.isShowing)
            send("#", "")
            assertFalse("# alone, later", overlay.isShowing)
            send("hi #", "hi ")
            assertFalse("# after a word", overlay.isShowing)
            send("hi #4", "hi #", idle = false)
            assertTrue("#4", overlay.isShowing)
        } finally {
            controller.destroy()
        }
    }
}
