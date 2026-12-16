package com.rrajath.expander.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.rrajath.expander.data.Snippet
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ko-rKR-w412dp-h900dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val banks = listOf("국민은행", "토스뱅크", "신한은행", "카카오뱅크", "우리은행", "하나은행")
    private val numbers = listOf("123456-00-0001", "1000-0000-0002", "110-000-0003", "3333-00-0004", "1002-000-0005", "123-000-0006")
    private val rows = banks.mapIndexed { i, bank -> Snippet(trigger = "계좌${i+1}", expansion = numbers[i], alias = bank) }
    private fun render(panel: View, name: String = "", dark: Boolean = false) {
        panel.measure(View.MeasureSpec.makeMeasureSpec(1122, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(897, View.MeasureSpec.AT_MOST))
        panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
        val bitmap = Bitmap.createBitmap(panel.width, panel.height, Bitmap.Config.ARGB_8888)
        val palette = PickerPalette(dark)
        panel.background = FluidSuggestionSurface(palette.surfaceTop, palette.surfaceBottom, palette.edge, 66f, 2f)
        panel.draw(Canvas(bitmap))
        if (name.isNotEmpty()) java.io.File("build/picker").apply { mkdirs() }.resolve( "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,it)
        }
        bitmap.recycle()
    }
    @Test fun cardsAndNumbers() {
        for (dark in listOf(false,true)) {
            var picked: Snippet? = null
            val controls = SuggestionPanels(context, rows, "계좌", dark,
                if (dark) -1 else 0xff18202e.toInt(),1122) { picked = it }
            val grid = controls.grid() as ViewGroup
            render(grid,"grid-$dark",dark)
            val cards = grid.getChildAt(1) as RecyclerView
            assertEquals(6, cards.childCount)
            cards.getChildAt(5).performClick()
            assertEquals(rows.last(), picked)
            picked = null
            val strip = controls.strip() as ViewGroup
            render(strip)
            val keys = strip.getChildAt(1) as RecyclerView
            keys.getChildAt(1).performClick()
            render(strip,"strip-$dark",dark)
            assertNull(picked)
            (strip.getChildAt(0) as ViewGroup).getChildAt(1).performClick()
            assertEquals(rows[1], picked)
        }
    }
    @Test fun reachLastOfMany() {
        val many = (1..120).map { Snippet(trigger = "이메일$it", expansion = "mail$it@example.org") }
        var picked: Snippet? = null
        val controls = SuggestionPanels(context, many, "이메일", false, 0xff18202e.toInt(),1122) { picked = it }
        for (grid in listOf(true,false)) {
            val view = (if (grid) controls.grid() else controls.strip()) as ViewGroup
            render(view)
            val list = view.getChildAt(1) as RecyclerView
            assertTrue(list.childCount < 120)
            list.scrollToPosition(119)
            render(view)
            list.findViewHolderForAdapterPosition(119)!!.itemView.performClick()
            if (!grid) (view.getChildAt(0) as ViewGroup).getChildAt(1).performClick()
            assertEquals(many.last(), picked)
            picked = null
        }
    }

    @Test fun scrubChangesOnlyPreview() {
        var picked: Snippet? = null
        val view = SuggestionPanels(context, rows, "계좌", false, -1, 1122) { picked = it }.strip() as ViewGroup
        render(view)
        val strip = view.getChildAt(1) as RecyclerView
        fun touch(action: Int, x: Float) {
            val event = android.view.MotionEvent.obtain(0L, 10L, action, x, 40f, 0)
            strip.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(android.view.MotionEvent.ACTION_DOWN, 70f)
        touch(android.view.MotionEvent.ACTION_MOVE, 430f)
        touch(android.view.MotionEvent.ACTION_MOVE, 810f)
        touch(android.view.MotionEvent.ACTION_UP, 810f)
        render(view)
        assertNull(picked)
        (view.getChildAt(0) as ViewGroup).getChildAt(1).performClick()
        assertEquals(rows[4], picked)
    }

    @Test fun longAddressSpansBothColumns() {
        val address = Snippet(trigger = "주소1", expansion = "서울시 마포구 예시로 12, 101동 502호", alias = "집")
        val view = SuggestionPanels(context, listOf(address) + rows, "주소", false, 0xff18202e.toInt(),1122) {}.grid() as ViewGroup
        render(view)
        val list = view.getChildAt(1) as RecyclerView
        assertTrue(list.getChildAt(0).width > list.width * .9)
    }

    @Test fun tapSelectedNumberAgainInserts() {
        val accounts = (1..12).map { Snippet(trigger = "@계좌$it", expansion = "1000-$it", alias = "은행$it") }
        var picked: Snippet? = null
        val view = SuggestionPanels(context, accounts, "@계좌", false, -1, 1122) { picked = it }.strip() as ViewGroup
        render(view)
        val keys = view.getChildAt(1) as RecyclerView
        // Numbered groups label keys with the trigger's own number.
        assertEquals("3", (keys.findViewHolderForAdapterPosition(2)!!.itemView as android.widget.TextView).text.toString())
        keys.findViewHolderForAdapterPosition(2)!!.itemView.performClick()
        render(view)
        assertNull(picked)
        keys.findViewHolderForAdapterPosition(2)!!.itemView.performClick()
        assertEquals(accounts[2], picked)
    }

    @Test fun cappedCountReadsPlus() {
        val view = SuggestionPanels(context, rows, "계좌", false, -1, 1122, capped = true) {}.grid() as ViewGroup
        val header = view.getChildAt(0) as ViewGroup
        val texts = (0 until header.childCount).mapNotNull { (header.getChildAt(it) as? android.widget.TextView)?.text?.toString() }
        assertTrue(texts.toString(), "6+개" in texts)
    }

    @Test fun columnChoiceSurvivesRebuild() {
        SuggestionPanels.singleColumn = false
        val first = SuggestionPanels(context, rows, "계좌", false, -1, 1122) {}.grid() as ViewGroup
        val header = first.getChildAt(0) as ViewGroup
        header.getChildAt(header.childCount - 1).performClick()
        val again = SuggestionPanels(context, rows, "계좌", false, -1, 1122) {}.grid() as ViewGroup
        val manager = (again.getChildAt(1) as RecyclerView).layoutManager as androidx.recyclerview.widget.GridLayoutManager
        assertEquals(1, manager.spanCount)
        SuggestionPanels.singleColumn = false
    }
}
