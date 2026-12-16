package com.rrajath.expander.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rrajath.expander.data.Snippet
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAccessibilityRecord

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h900dp")
class ServiceInputTest {
    @Test fun minimumTwoThroughService() {
        val controller = Robolectric.buildService(TextExpansionService::class.java).create()
        val service = controller.get()
        TextExpansionService.setPartialSuggestionsEnabled(service, true)
        TextExpansionService.setPartialSuggestionsMinLength(service, 2)
        val overlay = service.javaClass.getDeclaredField("suggestionOverlay").apply {
            isAccessible = true
        }.get(service) as SnippetSuggestionOverlay
        fun send(value: String, before: String = "", nodeValue: String = value, password: Boolean = false, own: Boolean = false, hint: Boolean = false, clear: Boolean = false) {
            val node = AccessibilityNodeInfo().apply {
                isPassword = password
                isShowingHintText = hint
                if (own) packageName = service.packageName
                isEditable = true
                isFocused = true
                isVisibleToUser = true
                text = nodeValue
                setTextSelection(nodeValue.length, nodeValue.length)
                setBoundsInScreen(Rect(30, 120, 360, 160))
            }
            val event = AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED).apply {
                text.add(value)
                beforeText = before
                fromIndex = 0
                removedCount = before.length
                addedCount = if (clear) 0 else value.length
            }
            Shadow.extract<ShadowAccessibilityRecord>(event).setSourceNode(node)
            service.onAccessibilityEvent(event)
        }
        try {
            for (first in listOf("계", "a", "1", "😀", "계", "e\u0301")) {
                val second = first + "좌"
                service.javaClass.getDeclaredField("rankedSuggestions").apply {
                    isAccessible = true
                    set(service, listOf(Snippet(trigger = second + "1", expansion = "test")))
                }
                send(first)
                assertFalse("first $first", overlay.isShowing)
                send(second, first, nodeValue = first)
                assertFalse("pending editor $first", overlay.isShowing)
                send(second, first)
                assertTrue("second $second", overlay.isShowing)
                send(first, second)
                assertFalse("delete $first", overlay.isShowing)
                send(second, first)
                send(second, hint = true)
                assertFalse("hint text", overlay.isShowing)
                send(second, "QA-000-2", clear = true)
                assertFalse("empty field exposing matching hint", overlay.isShowing)
                send(second, password = true)
                assertFalse("password", overlay.isShowing)
                send(second, own = true)
                assertFalse("own editor", overlay.isShowing)
                send(second, first)
                service.onInterrupt()
                assertFalse("interrupt", overlay.isShowing)
            }
        } finally {
            controller.destroy()
        }
    }
}
