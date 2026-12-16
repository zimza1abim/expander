package com.rrajath.expander.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import com.rrajath.expander.data.Snippet
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h900dp")
class OverlayTest {
    class Host : AccessibilityService() {
        override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
        override fun onInterrupt() {}
    }

    @Test fun popupRejectsShortTokenEvenWithCachedMatches() {
        val host = Robolectric.buildService(Host::class.java).create().get()
        val overlay = SnippetSuggestionOverlay(host) {}
        val rows = listOf(Snippet(trigger = "계좌1", expansion = "example"))
        val bounds = Rect(30, 120, 380, 160)
        for (layout in SuggestionMenuLayout.entries) {
            TextExpansionService.setPartialSuggestionsMinLength(host, 1)
            overlay.show(rows, bounds, layout, SuggestionColorMode.AUTO, token = "계")
            assertTrue(overlay.isShowing)
            TextExpansionService.setPartialSuggestionsMinLength(host, 2)
            overlay.show(rows, bounds, layout, SuggestionColorMode.AUTO, token = "계")
            assertTrue(!overlay.isShowing)
        }
    }

    @Test fun openAndFilter() {
        val host = Robolectric.buildService(Host::class.java).create().get()
        val overlay = SnippetSuggestionOverlay(host) {}
        val rows = (1..15).map { Snippet(trigger = "abc$it", expansion = "테스트 $it") }
        for (layout in SuggestionMenuLayout.entries) {
            for (count in listOf(15, 6, 1)) {
                overlay.show(rows.take(count), Rect(30, 260, 380, 310), layout, SuggestionColorMode.AUTO, token = "abc")
                assertTrue(overlay.isShowing)
                val root = overlay.javaClass.getDeclaredField("view").apply {
                    isAccessible = true
                }.get(overlay) as android.view.View
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                val bitmap = android.graphics.Bitmap.createBitmap(1080, 1200, android.graphics.Bitmap.Config.ARGB_8888)
                root.draw(android.graphics.Canvas(bitmap))
                bitmap.recycle()
            }
            overlay.dismiss()
        }
    }

    @Test fun selectTwelfthEmail() {
        val host = Robolectric.buildService(Host::class.java).create().get()
        var selected: Snippet? = null
        val overlay = SnippetSuggestionOverlay(host) { selected = it }
        val rows = SnippetSuggestionMatcher.ranked((12 downTo 1).map {
            Snippet(trigger = "@이메일$it", expansion = "user$it@example.com", alias = if (it == 12) "회사" else null)
        })
        assertEquals((1..12).map { "@이메일$it" }, rows.map { it.trigger })
        overlay.show(rows, Rect(30, 120, 380, 160), SuggestionMenuLayout.LIST, SuggestionColorMode.DARK, token = "@이메일")
        val root = overlay.javaClass.getDeclaredField("view").apply {
            isAccessible = true
        }.get(overlay) as android.widget.LinearLayout
        fun layout() {
            root.measure(View.MeasureSpec.makeMeasureSpec(344, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 344, 360)
        }
        layout()
        val dock = root.getChildAt(0) as android.widget.LinearLayout
        val rail = dock.getChildAt(0) as RecyclerView
        rail.scrollToPosition(5)
        layout()
        rail.findViewHolderForAdapterPosition(5)!!.itemView.performClick()
        assertEquals("user6@example.com", selected?.expansion)
        assertTrue(dock.getChildAt(1).performClick())
        layout()
        assertTrue(root.getChildAt(0).contentDescription.startsWith("@이메일, 12"))
        val list = root.getChildAt(1) as RecyclerView
        list.scrollToPosition(11)
        layout()
        val item = list.findViewHolderForAdapterPosition(11)!!.itemView as android.view.ViewGroup
        assertEquals("12", (item.getChildAt(0) as android.widget.TextView).text.toString())
        assertTrue(item.contentDescription.contains("회사"))
        item.performClick()
        assertEquals("user12@example.com", selected?.expansion)
        root.getChildAt(0).performClick()
        layout()
        assertEquals(1, root.childCount)
        overlay.dismiss()
    }

    @Test fun panelNeverCoversASmallField() {
        val host = Robolectric.buildService(Host::class.java).create().get()
        val overlay = SnippetSuggestionOverlay(host) {}
        val rows = (1..6).map { Snippet(trigger = "@계좌$it", expansion = "1000-$it") }
        val metrics = host.resources.displayMetrics
        val keyboardTop = (metrics.heightPixels * 0.62f).toInt()
        val field = Rect(30, keyboardTop - (60 * metrics.density).toInt(), 380, keyboardTop - (20 * metrics.density).toInt())
        // Plenty of room above the field: the card panel is allowed.
        overlay.show(rows, field, SuggestionMenuLayout.CARD_GRID, SuggestionColorMode.AUTO, keyboardTop, token = "@계좌")
        val params = overlay.javaClass.getDeclaredField("lastParams").apply { isAccessible = true }.get(overlay)
            as android.view.WindowManager.LayoutParams
        assertTrue("panel must sit above the field", params.y + params.height <= field.top)
        overlay.dismiss()
    }

    @Test fun upgradeDatabasePreservesDisabledTriggers() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val name = "migration-test"
        context.openOrCreateDatabase(name, 0, null).use { db ->
            db.execSQL("CREATE TABLE snippets (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, trigger TEXT NOT NULL, expansion TEXT NOT NULL, isEnabled INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
            db.execSQL("INSERT INTO snippets VALUES(1, '@주소1', '서울시', 0, 11, 22)")
            db.version = 1
        }
        val db = androidx.room.Room.databaseBuilder(context,
            com.rrajath.expander.data.AppDatabase::class.java, name)
            .addMigrations(com.rrajath.expander.data.AppDatabase.addAlias).build()
        try {
            kotlinx.coroutines.runBlocking {
                val dao = db.snippetDao()
                val old = Snippet(1, "@주소1", "서울시", false, 11, 22)
                assertEquals(old, dao.snapshot().single())
                dao.update(old.copy(alias = "집"))
                assertEquals("집", dao.snapshot().single().alias)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
