package com.rrajath.expander.service

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.animation.ValueAnimator
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.widget.LinearLayout
import android.widget.TextView
import com.rrajath.expander.data.Snippet

/** Keeps one non-focusable picker inside the usable screen while the keyboard moves. */
internal class SnippetSuggestionOverlay(
    private val service: AccessibilityService,
    private val onClosed: () -> Unit = {},
    private val onSelected: (Snippet) -> Unit
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var expanded = false
    private var toggle: (() -> Unit)? = null
    private data class ContentKey(val snippets: List<Snippet>, val layout: SuggestionMenuLayout,
        val dark: Boolean, val ink: Int, val width: Int, val fontScale: Float, val density: Float, val showHeader: Boolean,
        val token: String, val panel: Boolean, val capped: Boolean)
    private var contentKey: ContentKey? = null
    private var lastAnchor: Rect? = null
    private var lastSafeBounds: Rect? = null
    private var measuredContentHeight = 0
    val isShowing: Boolean get() = view != null
    private var lastParams: WindowManager.LayoutParams? = null
    private val readingFont = Typeface.DEFAULT
    private val fluidEase = PathInterpolator(0.16f, 1f, 0.3f, 1f)

    fun show(
        snippets: List<Snippet>,
        anchor: Rect,
        layout: SuggestionMenuLayout,
        colorMode: SuggestionColorMode,
        keyboardTop: Int? = null,
        resultColor: SuggestionResultColor = SuggestionResultColor.DEFAULT,
        customResultColor: Int = 0xFF185ABD.toInt(),
        token: String,
        capped: Boolean = false
    ) {
        if (snippets.isEmpty() || !SnippetSuggestionMatcher.meetsMinimum(token,
                TextExpansionService.getPartialSuggestionsMinLength(service))) {
            dismiss()
            return
        }
        if (contentKey?.token != token || contentKey?.layout != layout) expanded = layout == SuggestionMenuLayout.FULL
        toggle = {
            expanded = !expanded
            show(snippets, anchor, layout, colorMode, keyboardTop, resultColor, customResultColor, token, capped)
        }

        val density = service.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val metrics = windowManager.currentWindowMetrics
        val screenWidth = metrics.bounds.width()
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val safeLeft = insets.left + dp(8)
        val safeRight = screenWidth - insets.right - dp(8)
        val safeTop = insets.top + dp(8)
        val safeBottom = minOf(metrics.bounds.height() - insets.bottom, keyboardTop ?: Int.MAX_VALUE) - dp(8)
        if (safeRight <= safeLeft || safeBottom - safeTop < dp(48)) { dismiss(); return }
        val listWidth = minOf(dp(344), safeRight - safeLeft)
        // Keep the rail stable while typing; only narrow screens reduce its width.
        val railWidth = minOf(safeRight - safeLeft, dp(320))
        val room = maxOf(safeBottom - anchor.bottom, anchor.top - safeTop) - dp(6)
        val modern = layout == SuggestionMenuLayout.CARD_GRID || layout == SuggestionMenuLayout.NUMBER_STRIP
        // Full-screen editors can report the entire app as their field bounds.
        val screenRoom = safeBottom - safeTop
        val panelRoom = if (room >= dp(150)) room else minOf(screenRoom, maxOf(dp(150), screenRoom / 2))
        // A panel without room beside the field would be drawn over it, hiding what the user
        // types. Allow that only for full-screen editors; normal fields fall back to the slim dock.
        val fullScreenEditor = anchor.height() > screenRoom / 2
        val panel = modern && (room >= dp(150) || (fullScreenEditor && panelRoom >= dp(150)))
        val widthLimit = if (panel) minOf(dp(374), safeRight - safeLeft) else if (expanded) listWidth else railWidth
        val dark = colorMode == SuggestionColorMode.DARK ||
            (colorMode == SuggestionColorMode.AUTO && service.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val palette = PickerPalette(dark)
        // A custom color chosen on one theme must stay legible on the other.
        val ink = SuggestionResultColor.readable(
            if (resultColor == SuggestionResultColor.CUSTOM) customResultColor else resultColor.argb(dark),
            palette.surfaceTop)
        val below = (safeBottom - anchor.bottom - dp(6)).coerceAtLeast(0)
        val above = (anchor.top - dp(6) - safeTop).coerceAtLeast(0)
        val showHeader = expanded && maxOf(above, below) >= dp(120)
        val key = ContentKey(snippets, layout, dark, ink, widthLimit,
            service.resources.configuration.fontScale, density, showHeader, token, panel, capped)
        val safeBounds = Rect(safeLeft, safeTop, safeRight, safeBottom)
        // Watchdog calls must not measure, rebuild, or redraw an unchanged popup.
        if (view != null && key == contentKey && lastAnchor == anchor && lastSafeBounds == safeBounds) return
        val primary = ink
        val secondary = palette.muted

        val container = if (key == contentKey && view != null) view as LinearLayout else LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            elevation = dp(10).toFloat()
            outlineAmbientShadowColor = Color.BLACK
            outlineSpotShadowColor = Color.BLACK
            background = FluidSuggestionSurface(palette.surfaceTop, palette.surfaceBottom, palette.edge,
                dp(if (panel) 22 else if (showHeader) 18 else 26).toFloat(), maxOf(1f, density * 0.75f))
            clipToOutline = true
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            defaultFocusHighlightEnabled = false
        }

        val heightLimit = minOf(if (panel) minOf(dp(299), panelRoom) else dp(420), safeBottom - safeTop)
        if (key != contentKey || view == null) {
            if (panel) {
                val panels = SuggestionPanels(service, snippets, token, dark, ink, widthLimit, capped, ::close, onSelected)
                val content = if (layout == SuggestionMenuLayout.CARD_GRID) panels.grid() else panels.strip()
                container.addView(content, LinearLayout.LayoutParams(-1, -2))
            } else {
                val vertical = showHeader
                val group = SnippetSuggestionMatcher.numberedGroup(snippets)
                val accent = palette.bloom
                if (showHeader) {
                    val korean = service.resources.configuration.locales[0].language == "ko"
                    val title = group ?: token
                    val shown = if (capped) "${snippets.size}+" else snippets.size.toString()
                    val count = if (korean) "${shown}개" else shown
                    val header = LinearLayout(service).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(16), dp(10), dp(16), dp(10))
                        minimumHeight = dp(48)
                        contentDescription = "$title, $count, " + if (korean) "접기" else "Collapse"
                        background = pressBackground(::dp)
                        setOnClickListener { toggle?.invoke() }
                        addView(label("✿  ", accent, 14f, Typeface.DEFAULT_BOLD))
                        addView(label(title, palette.text, 15f, Typeface.DEFAULT_BOLD),
                            LinearLayout.LayoutParams(0, -2, 1f))
                        addView(label(if (korean) "$count · 접기" else "$count · Less", secondary, 13f, Typeface.DEFAULT_BOLD))
                        addView(label("✕", secondary, 17f, Typeface.DEFAULT).apply {
                            gravity = Gravity.CENTER
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                            contentDescription = if (korean) "추천 닫기" else "Close suggestions"
                            background = pressBackground(::dp)
                            setOnClickListener { close() }
                        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(6) })
                    }
                    container.addView(header, LinearLayout.LayoutParams(-1, -2))
                }
                val results = RecyclerView(service).apply {
                    layoutManager = LinearLayoutManager(service,
                        if (vertical) RecyclerView.VERTICAL else RecyclerView.HORIZONTAL, false)
                    itemAnimator = null
                    if (!vertical) {
                        androidx.recyclerview.widget.PagerSnapHelper().attachToRecyclerView(this)
                    }
                    if (vertical) addItemDecoration(object : RecyclerView.ItemDecoration() {
                        private val line = android.graphics.Paint().apply {
                            color = (secondary and 0x00FFFFFF) or 0x30000000
                            strokeWidth = maxOf(1f, density * 0.5f)
                        }
                        override fun onDrawOver(canvas: android.graphics.Canvas, parent: RecyclerView, state: RecyclerView.State) {
                            for (i in 0 until parent.childCount) {
                                val y = parent.getChildAt(i).top.toFloat() + line.strokeWidth / 2
                                canvas.drawLine(dp(14).toFloat(), y, (parent.width - dp(14)).toFloat(), y, line)
                            }
                        }
                    })
                    overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                    adapter = object : RecyclerView.Adapter<ResultHolder>() {
                        override fun getItemCount() = snippets.size

                        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) =
                            ResultHolder(vertical, primary, palette, group, token, ::dp)

                        override fun onBindViewHolder(holder: ResultHolder, position: Int) {
                            holder.bind(snippets[position], position, snippets.size)
                        }
                    }
                }
                if (vertical) {
                    container.addView(results, LinearLayout.LayoutParams(-1, -2))
                } else {
                    // The thumb control stays pinned while the choices slide behind it.
                    val dock = LinearLayout(service).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(4), dp(4), dp(4), dp(4))
                        addView(results, LinearLayout.LayoutParams(0, -2, 1f))
                    }
                    if (maxOf(above, below) >= dp(120)) {
                        val button = TextView(service).apply {
                            // Plain words instead of "1/10 ⌃": each row already shows its number.
                            val shown = if (capped) "${snippets.size}+" else snippets.size.toString()
                            text = if (service.resources.configuration.locales[0].language == "ko")
                                "전체 $shown" else "All $shown"
                            textSize = 14f
                            typeface = Typeface.DEFAULT_BOLD
                            gravity = Gravity.CENTER
                            minWidth = dp(56)
                            minHeight = dp(48)
                            setPadding(dp(12), 0, dp(12), 0)
                            setTextColor(palette.onSolid)
                            background = RippleDrawable(ColorStateList.valueOf(0x38FFFFFF),
                                shape(palette.solid, Color.TRANSPARENT, dp(24), 0), null)
                            contentDescription = if (service.resources.configuration.locales[0].language == "ko")
                                "전체 ${snippets.size}개 펼치기" else "Show all ${snippets.size}"
                            setOnClickListener { toggle?.invoke() }
                        }
                        dock.addView(button)
                    }
                    container.addView(dock, LinearLayout.LayoutParams(-1, -2))
                }
            }
        }
        // Bound measurement so even thousands of results only inflate a viewport.
        if (key != contentKey || view == null || lastSafeBounds != safeBounds || (panel && lastAnchor != anchor)) {
            container.measure(View.MeasureSpec.makeMeasureSpec(widthLimit, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightLimit, View.MeasureSpec.AT_MOST))
            measuredContentHeight = container.measuredHeight.coerceAtLeast(dp(48))
        }
        val width = widthLimit
        val desiredHeight = measuredContentHeight
        val placeBelow = below >= desiredHeight || below >= above
        val available = if (panel) panelRoom else if (placeBelow) below else above
        val height = minOf(desiredHeight, heightLimit, maxOf(dp(48), available), safeBottom - safeTop)
        val x = (safeLeft + safeRight - width) / 2
        val y = (if (panel && room < dp(150)) safeBottom - height
            else if (placeBelow && panel && keyboardTop != null) safeBottom - height
            else if (placeBelow) anchor.bottom + dp(6) else anchor.top - height - dp(6))
            .coerceIn(safeTop, safeBottom - height)

        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            this.x = x
            this.y = y
        }
        try {
            val current = view as? LinearLayout
            if (current == null) {
                windowManager.addView(container, params)
                view = container
                if (ValueAnimator.areAnimatorsEnabled()) {
                    container.alpha = 0.94f
                    container.scaleX = 0.98f
                    container.scaleY = 0.96f
                    container.translationY = dp(if (placeBelow) -3 else 3).toFloat()
                    container.pivotX = (anchor.exactCenterX() - x).coerceIn(0f, width.toFloat())
                    container.pivotY = if (placeBelow) 0f else height.toFloat()
                    container.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                        .setInterpolator(fluidEase).setDuration(140).start()
                }
            } else {
                if (container !== current) {
                    current.removeAllViews()
                    while (container.childCount > 0) {
                        val child = container.getChildAt(0)
                        container.removeView(child)
                        current.addView(child)
                    }
                    current.background = container.background
                    current.setPadding(container.paddingLeft, container.paddingTop, container.paddingRight, container.paddingBottom)
                }
                if (lastParams?.let { it.x != x || it.y != y || it.width != width || it.height != height } != false) {
                    windowManager.updateViewLayout(current, params)
                }
            }
            contentKey = key
            lastParams = params
            lastAnchor = Rect(anchor)
            lastSafeBounds = safeBounds
        } catch (_: Exception) {
            dismiss()
        }
    }

    private inner class ResultHolder(
        private val vertical: Boolean, primary: Int, private val palette: PickerPalette,
        private val group: String?, private val token: String, dp: (Int) -> Int
    ) : RecyclerView.ViewHolder(LinearLayout(service)) {
        private val body = label("", primary, 15f, Typeface.create("sans-serif-medium", Typeface.NORMAL)).apply {
            maxLines = if (vertical) 3 else 1
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        private val detail = label("", palette.muted, 12f, readingFont)
        private val radius = dp(12)
        private val badge = label("", palette.onTone, 12f, Typeface.DEFAULT_BOLD).apply {
            gravity = Gravity.CENTER
            minWidth = dp(26)
            minHeight = dp(24)
            setPadding(dp(6), 0, dp(6), 0)
        }

        init {
            val column = LinearLayout(service).apply {
                orientation = LinearLayout.VERTICAL
                detail.setPadding(0, 0, 0, dp(3))
                addView(detail)
                addView(body)
            }
            (itemView as LinearLayout).apply {
                layoutParams = RecyclerView.LayoutParams(-1, -2)
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                if (vertical) setPadding(dp(14), dp(9), dp(14), dp(9))
                else setPadding(dp(9), dp(4), dp(10), dp(4))
                background = pressBackground(dp)
                if (vertical || group != null) addView(badge, LinearLayout.LayoutParams(-2, -2).apply {
                    marginEnd = dp(if (vertical) 11 else 7)
                })
                if (!vertical) body.ellipsize = TextUtils.TruncateAt.MIDDLE
                addView(column, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }

        fun bind(snippet: Snippet, position: Int, total: Int) {
            body.text = PickerPalette.preview(snippet.expansion, 138)
            detail.text = if (!vertical && group != null)
                listOfNotNull(group, snippet.alias).joinToString(" · ")
            else if (group != null) snippet.alias else
                android.text.SpannableStringBuilder(palette.trigger(snippet.trigger, token)).apply {
                    snippet.alias?.takeIf { it.isNotBlank() }?.let { append("  ·  ").append(it) }
                }
            detail.visibility = if (detail.text.isNullOrBlank()) View.GONE else View.VISIBLE
            badge.text = if (group != null) snippet.trigger.drop(group.length) else (position + 1).toString()
            badge.background = shape(palette.tone(badge.text.toString(), position), Color.TRANSPARENT, radius, 0)
            itemView.contentDescription = listOfNotNull(snippet.trigger, snippet.alias, body.text,
                "${position + 1}/$total").joinToString(", ")
            itemView.setOnClickListener { onSelected(snippet) }
        }
    }

    private fun label(text: String, color: Int, size: Float, typeface: Typeface) = TextView(service).apply {
        this.text = text
        setTextColor(color)
        textSize = size
        this.typeface = typeface
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun pressBackground(dp: (Int) -> Int) = RippleDrawable(
        ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),
            intArrayOf(0x24808080, Color.TRANSPARENT)),
        null,
        shape(Color.WHITE, Color.TRANSPARENT, dp(14), 0)
    )

    private fun shape(color: Int, stroke: Int, radius: Int, strokeWidth: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
        if (strokeWidth > 0) setStroke(strokeWidth, stroke)
    }

    /** The user closed the popup on purpose; the service keeps it closed for this word. */
    private fun close() {
        dismiss()
        onClosed()
    }

    fun dismiss() {
        expanded = false
        toggle = null
        contentKey = null
        lastParams = null
        lastAnchor = null
        lastSafeBounds = null
        measuredContentHeight = 0
        val current = view ?: return
        current.animate().cancel()
        view = null
        try {
            windowManager.removeView(current)
        } catch (_: Exception) {
            // Already gone.
        }
    }
}
