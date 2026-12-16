package com.rrajath.expander.service

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.view.*
import android.widget.*
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.rrajath.expander.data.Snippet
import kotlin.math.roundToInt

/** All controls live inside one non-focusable accessibility window. */
internal class SuggestionPanels(
    private val context: Context,
    private val rows: List<Snippet>,
    private val token: String,
    private val dark: Boolean,
    ink: Int,
    private val width: Int,
    /** True when the result limit cut the list short: counts then read "10+". */
    private val capped: Boolean = false,
    private val close: (() -> Unit)? = null,
    private val select: (Snippet) -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private val fontScale = context.resources.configuration.fontScale
    private val group = SnippetSuggestionMatcher.numberedGroup(rows)
    private val ko = context.resources.configuration.locales[0].language == "ko"
    private val palette = PickerPalette(dark)
    /** The chosen result color, corrected if it would be unreadable on a card. */
    private val ink = SuggestionResultColor.readable(ink, palette.card)
    private val previews = arrayOfNulls<String>(rows.size)
    private fun dp(n: Int) = (density * n).roundToInt()
    private fun badge(i: Int) = group?.let { rows[i].trigger.drop(it.length) } ?: (i + 1).toString()
    private fun title(i: Int) = rows[i].alias?.takeIf { it.isNotBlank() } ?: rows[i].trigger
    private fun preview(i: Int) = previews[i] ?: PickerPalette.preview(rows[i].expansion).also { previews[i] = it }

    /** Alias in bold, then the trigger with the typed part lit up. */
    private fun name(i: Int): CharSequence {
        val alias = rows[i].alias?.takeIf { it.isNotBlank() }
            ?: return palette.trigger(rows[i].trigger, token, palette.text)
        return SpannableStringBuilder(alias).append("  ").append(palette.trigger(rows[i].trigger, token, palette.muted, .86f))
    }

    private fun card(radius: Int, fill: Int = palette.card, line: Int = palette.cardLine) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (line != Color.TRANSPARENT) setStroke(maxOf(1, dp(1) / 2 + 1), line)
    }
    private fun touch(radius: Int, fill: Int = palette.card, line: Int = palette.cardLine) =
        RippleDrawable(ColorStateList.valueOf(palette.ripple), card(radius, fill, line), null)
    private fun label(size: Int, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun line() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun closeButton() = close?.let { dismiss ->
        label(17, palette.muted).apply {
            gravity = Gravity.CENTER
            text = "✕"
            contentDescription = if (ko) "추천 닫기" else "Close suggestions"
            background = RippleDrawable(ColorStateList.valueOf(palette.ripple), null,
                card(24, Color.WHITE, Color.TRANSPARENT))
            setOnClickListener { dismiss() }
        }
    }
    private class Holder(val root: View, val bind: (Int) -> Unit) : RecyclerView.ViewHolder(root)

    companion object {
        /** Grid column choice, kept for the life of the service process. */
        @Volatile internal var singleColumn = false
    }
    private fun adapter(create: () -> Holder) = object : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = create()
        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(position)
    }

    fun grid(): View {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(8), dp(8))
        }
        val header = line().apply { setPadding(dp(8), 0, 0, 0) }
        header.addView(label(15, palette.bloom, true).apply {
            text = "✿"
            setPadding(0, 0, dp(7), 0)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
        header.addView(label(17, palette.text, true).apply {
            text = group ?: token
            maxWidth = this@SuggestionPanels.width / 2
        })
        header.addView(label(12, palette.muted, true).apply {
            val shown = if (capped) "${rows.size}+" else rows.size.toString()
            text = if (ko) "${shown}개" else shown
            letterSpacing = .08f
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        // The user's one/two column choice outlives a single keystroke.
        val columns = if (width >= dp(320) && fontScale <= 1.24f && rows.size > 1 && !singleColumn) 2 else 1
        val canSplit = width >= dp(320) && fontScale <= 1.24f && rows.size > 1
        val manager = GridLayoutManager(context, columns)
        val measure = label(14, ink).paint
        val halfWidth = width / 2 - dp(38)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                if (manager.spanCount == 1) return 1
                // Measure the bounded preview, never the whole (possibly huge) expansion.
                val value = preview(position)
                return if (value.length > 40 || '\n' in rows[position].expansion.take(400) ||
                    measure.measureText(value) > halfWidth) 2 else 1
            }
        }
        val list = RecyclerView(context).apply {
            layoutManager = manager
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            adapter = adapter { card() }
        }
        if (rows.size > 6) {
            // Swipe by six, or scroll normally when cards span multiple lines.
            list.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                var startX = 0f
                var startY = 0f
                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { startX = e.x; startY = e.y }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = e.x - startX
                            if (kotlin.math.abs(dx) > dp(42) && kotlin.math.abs(dx) > kotlin.math.abs(e.y - startY) * 2) {
                                // Page by what is actually on screen: wide cards take a whole row.
                                val first = manager.findFirstCompletelyVisibleItemPosition()
                                    .takeIf { it >= 0 } ?: manager.findFirstVisibleItemPosition().coerceAtLeast(0)
                                val last = manager.findLastCompletelyVisibleItemPosition().coerceAtLeast(first)
                                val page = (last - first + 1).coerceAtLeast(1)
                                val next = if (dx < 0) first + page else (first - page).coerceAtLeast(0)
                                if (next in rows.indices && next != first) manager.scrollToPositionWithOffset(next, 0)
                                return true
                            }
                        }
                    }
                    return false
                }
            })
        }
        if (canSplit) {
            val change = label(20, palette.muted).apply {
                gravity = Gravity.CENTER
                fun describe() {
                    val single = manager.spanCount == 1
                    text = if (single) "⊞" else "☰"
                    contentDescription = if (single) (if (ko) "두 열로 보기" else "Two columns")
                        else (if (ko) "한 열로 보기" else "Single column")
                }
                describe()
                setOnClickListener {
                    val single = manager.spanCount == 2
                    singleColumn = single
                    manager.spanCount = if (single) 1 else 2
                    describe()
                }
            }
            header.addView(change, dp(44), dp(48))
        }
        closeButton()?.let { header.addView(it, dp(44), dp(48)) }
        header.minimumHeight = dp(48)
        panel.addView(header, -1, -2)
        panel.addView(list, -1, -2)
        return panel
    }

    private fun card(): Holder {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = RecyclerView.LayoutParams(-1, -2).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            background = touch(14)
            minimumHeight = dp(48)
            setPadding(dp(10), dp(9), dp(12), dp(10))
        }
        val number = label(12, palette.onTone, true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(24)
            minHeight = dp(22)
            setPadding(dp(6), 0, dp(6), 0)
        }
        val name = label(14, palette.text, true)
        val value = label(14, ink).apply {
            maxLines = 3
            setLineSpacing(dp(1).toFloat(), 1f)
            setPadding(0, dp(5), 0, 0)
        }
        root.addView(line().apply {
            addView(number)
            addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        }, -1, -2)
        root.addView(value, -1, -2)
        return Holder(root) { i ->
            val n = badge(i)
            number.text = n
            number.background = card(11, palette.tone(n, i), Color.TRANSPARENT)
            name.text = name(i)
            value.text = preview(i)
            root.contentDescription = listOfNotNull(rows[i].trigger, rows[i].alias, value.text).joinToString(", ")
            root.setOnClickListener { select(rows[i]) }
        }
    }

    fun strip(): View {
        var chosen = 0
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        val name = label(13, palette.text, true)
        val value = label(20, ink, true).apply {
            setPadding(0, dp(4), 0, 0)
            maxLines = 2
            setAutoSizeTextTypeUniformWithConfiguration(14, 21, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        val confirm = object : View(context) {
            private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.onBloom
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                style = Paint.Style.STROKE
            }
            private val arrow = Path().apply {
                moveTo(10f, -6f); lineTo(10f, -3f); quadTo(10f, 3f, 5f, 3f)
                lineTo(-9f, 3f); moveTo(-3f, -3f); lineTo(-9f, 3f); lineTo(-3f, 9f)
            }
            override fun onDraw(canvas: Canvas) {
                canvas.save()
                canvas.translate(width / 2f, height / 2f)
                canvas.scale(density, density)
                pen.strokeWidth = 2.4f
                canvas.drawPath(arrow, pen)
                canvas.restore()
            }
        }.apply {
            background = touch(24, palette.bloom, Color.TRANSPARENT)
            contentDescription = if (ko) "선택한 문구 입력" else "Insert selection"
            setOnClickListener { select(rows[chosen]) }
        }
        val top = line().apply {
            setPadding(dp(4), 0, 0, dp(10))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(name, -1, -2)
                addView(value, -1, -2)
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
            addView(confirm, dp(48), dp(48))
            closeButton()?.let { addView(it, dp(40), dp(48)) }
        }
        fun showSelection() {
            val label = SpannableStringBuilder(name(chosen))
            if (rows.size > 6) label.append("    ${chosen + 1}/${rows.size}")
            name.text = label
            value.text = preview(chosen)
        }
        showSelection()
        panel.addView(top, -1, dp(77))
        val inner = width - 2 * dp(12)
        val slots = minOf(rows.size, 6, (inner / dp(48)).coerceAtLeast(1))
        val keys = RecyclerView(context).apply {
            if (rows.size > slots) {
                isHorizontalFadingEdgeEnabled = true
                setFadingEdgeLength(dp(15))
            }
            background = card(14)
            clipToOutline = true
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
        }
        fun choose(index: Int) {
            if (index !in rows.indices || index == chosen) return
            val previous = chosen
            chosen = index
            showSelection()
            keys.adapter?.notifyItemChanged(previous)
            keys.adapter?.notifyItemChanged(chosen)
            keys.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        keys.adapter = adapter {
            val key = label(17, palette.text, true).apply {
                gravity = Gravity.CENTER
                layoutParams = RecyclerView.LayoutParams(inner / slots, -1)
            }
            Holder(key) { i ->
                key.text = badge(i)
                // Tap a number to preview it; tap the same number again to insert it.
                // Recycled keys must not keep a shrunken size from a longer label.
                if (key.text.length > 2) key.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                else { key.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE); key.textSize = 17f }
                key.contentDescription = "${badge(i)}, ${title(i)}"
                key.isSelected = chosen == i
                key.setTextColor(if (key.isSelected) palette.onSolid else palette.text)
                key.background = if (key.isSelected) touch(11, palette.solid, Color.TRANSPARENT) else null
                key.setOnClickListener { if (chosen == i) select(rows[i]) else choose(i) }
            }
        }
        // With overflow, leave horizontal drag to RecyclerView so every number remains reachable.
        if (rows.size <= slots) keys.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var start = 0f
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) start = e.x
                if (e.actionMasked != MotionEvent.ACTION_MOVE || kotlin.math.abs(e.x - start) < dp(6)) return false
                onTouchEvent(rv, e)
                return true
            }
            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                if (e.actionMasked == MotionEvent.ACTION_MOVE || e.actionMasked == MotionEvent.ACTION_UP)
                    rv.findChildViewUnder(e.x, e.y)?.let { choose(rv.getChildAdapterPosition(it)) }
            }
        })
        panel.addView(keys, -1, dp(48))
        return panel
    }
}
