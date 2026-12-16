package com.rrajath.expander.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.rrajath.expander.data.AppDatabase
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.data.SnippetRepository
import com.rrajath.expander.util.ThemeMode
import com.rrajath.expander.util.ThemePreferences
import kotlinx.coroutines.*

class TextExpansionService : AccessibilityService() {

    private lateinit var repository: SnippetRepository
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var byTrigger: Map<String, Snippet> = emptyMap()
    private var rankedSuggestions: List<Snippet> = emptyList()
    private lateinit var suggestionOverlay: SnippetSuggestionOverlay
    private var suggestionTarget: SuggestionTarget? = null
    private var activeWindowCheck: Job? = null
    private var transitionCheck: Job? = null
    private var inputRefreshJob: Job? = null
    private var keyboardWasVisible = false
    private val preferencesListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        serviceScope.launch { dismissSuggestions() }
    }
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { dismissSuggestions() }
    }

    // Undo tracking
    private var lastExpansion: ExpansionHistory? = null
    // Text restored by backspace-undo; the next space keeps the literal trigger.
    private var suppression: Suppression? = null

    private data class Suppression(val field: AccessibilityNodeInfo, val text: String)

    // A word whose popup the user closed with ✕. It stays closed while they keep
    // typing that same word, and comes back for the next word.
    private var closedWord: ClosedWord? = null

    private data class ClosedWord(val field: AccessibilityNodeInfo, val start: Int, val value: String)

    private data class ExpansionHistory(
        val trigger: String,
        val expansion: String,
        val textBeforeTrigger: String,
        val field: AccessibilityNodeInfo
    )

    private data class SuggestionTarget(
        val node: AccessibilityNodeInfo,
        val token: TypedToken,
        val text: String,
        val matches: List<Snippet>
    )

    companion object {
        private const val PREFS_NAME = "expander_prefs"
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_SMART_PUNCTUATION_ENABLED = "smart_punctuation_enabled"
        private const val KEY_SMART_PUNCTUATION_CHARS = "smart_punctuation_chars"
        private const val KEY_PARTIAL_SUGGESTIONS_ENABLED = "partial_suggestions_enabled"
        private const val KEY_PARTIAL_SUGGESTIONS_MIN_LENGTH = "partial_suggestions_min_length"
        private const val KEY_PARTIAL_SUGGESTIONS_MAX_RESULTS = "partial_suggestions_max_results"
        private const val KEY_SUGGESTION_MENU_LAYOUT = "suggestion_menu_layout"
        private const val KEY_RESULT_COLOR = "suggestion_result_color"
        private const val KEY_CUSTOM_RESULT_COLOR = "suggestion_custom_result_color"

        const val DEFAULT_PARTIAL_SUGGESTIONS_MIN_LENGTH = 2
        const val DEFAULT_PARTIAL_SUGGESTIONS_MAX_RESULTS = Int.MAX_VALUE
        // Punctuation that should never have a space before it. If the keyboard's
        // symbol popup inserts one of these after a trailing space, the space is
        // removed and moved to after the punctuation instead. User-configurable via
        // Settings as a space-separated string; this is only the default.
        const val DEFAULT_SMART_PUNCTUATION_CHARS = "? ! , . ; : ) \" ' ] } ` ~"

        fun isServiceEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SERVICE_ENABLED, true)
        }

        fun setServiceEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SERVICE_ENABLED, enabled)
                .apply()
        }

        fun isSmartPunctuationEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_SMART_PUNCTUATION_ENABLED, true)
        }

        fun setSmartPunctuationEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SMART_PUNCTUATION_ENABLED, enabled)
                .apply()
        }

        /** Raw, space-separated string as edited by the user (may contain in-progress typing). */
        fun getSmartPunctuationCharsRaw(context: Context): String {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SMART_PUNCTUATION_CHARS, DEFAULT_SMART_PUNCTUATION_CHARS)
                ?: DEFAULT_SMART_PUNCTUATION_CHARS
        }

        fun setSmartPunctuationCharsRaw(context: Context, raw: String) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SMART_PUNCTUATION_CHARS, raw)
                .apply()
        }

        fun arePartialSuggestionsEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_PARTIAL_SUGGESTIONS_ENABLED, false)

        fun setPartialSuggestionsEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_PARTIAL_SUGGESTIONS_ENABLED, enabled).apply()
        }

        fun getPartialSuggestionsMinLength(context: Context): Int =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_PARTIAL_SUGGESTIONS_MIN_LENGTH, DEFAULT_PARTIAL_SUGGESTIONS_MIN_LENGTH)
                .coerceIn(1, 20)

        fun setPartialSuggestionsMinLength(context: Context, value: Int) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PARTIAL_SUGGESTIONS_MIN_LENGTH, value.coerceIn(1, 20)).apply()
        }

        fun getPartialSuggestionsMaxResults(context: Context): Int =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_PARTIAL_SUGGESTIONS_MAX_RESULTS, DEFAULT_PARTIAL_SUGGESTIONS_MAX_RESULTS)
                .coerceAtLeast(1)

        fun setPartialSuggestionsMaxResults(context: Context, value: Int) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt(KEY_PARTIAL_SUGGESTIONS_MAX_RESULTS, value.coerceAtLeast(1)).apply()
        }

        fun getSuggestionMenuLayout(context: Context): SuggestionMenuLayout {
            val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SUGGESTION_MENU_LAYOUT, SuggestionMenuLayout.CARD_GRID.name)
            if (stored == "HORIZONTAL") return SuggestionMenuLayout.LIST
            return runCatching { SuggestionMenuLayout.valueOf(stored ?: "") }
                .getOrDefault(SuggestionMenuLayout.LIST)
        }

        fun setSuggestionMenuLayout(context: Context, layout: SuggestionMenuLayout) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_SUGGESTION_MENU_LAYOUT, layout.name).apply()
        }

        fun getSuggestionColorMode(context: Context): SuggestionColorMode {
            return when (ThemePreferences.getThemeMode(context)) {
                ThemeMode.LIGHT -> SuggestionColorMode.LIGHT
                ThemeMode.DARK -> SuggestionColorMode.DARK
                ThemeMode.SYSTEM -> SuggestionColorMode.AUTO
            }
        }

        fun getSuggestionResultColor(context: Context): SuggestionResultColor =
            SuggestionResultColor.fromStored(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_RESULT_COLOR, null))

        fun setSuggestionResultColor(context: Context, color: SuggestionResultColor) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_RESULT_COLOR, color.name).apply()
        }

        fun getCustomResultColor(context: Context): Int =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_CUSTOM_RESULT_COLOR, 0xFF185ABD.toInt()) or 0xFF000000.toInt()

        fun setCustomResultColor(context: Context, color: Int) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putInt(KEY_CUSTOM_RESULT_COLOR, color or 0xFF000000.toInt())
                .putString(KEY_RESULT_COLOR, SuggestionResultColor.CUSTOM.name).apply()
        }

        /** Parses the raw space-separated string into single-character tokens, ignoring the rest. */
        fun parseSmartPunctuationChars(raw: String): Set<Char> {
            return raw.split(" ", "\t", "\n")
                .filter { it.length == 1 }
                .map { it[0] }
                .toSet()
        }

        /**
         * Checks if the accessibility service is actually enabled in system settings.
         * This is different from isServiceEnabled which only checks our internal preference.
         */
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val expectedComponentName = "${context.packageName}/${TextExpansionService::class.java.name}"
            val enabledServices = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            // Exact component match: a substring test also matched other services
            // whose names merely start with ours.
            return enabledServices?.split(':')?.any {
                it.equals(expectedComponentName, ignoreCase = true) ||
                    it.equals("${context.packageName}/.service.TextExpansionService", ignoreCase = true)
            } == true
        }
    }

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getDatabase(applicationContext)
        repository = SnippetRepository(database.snippetDao())
        suggestionOverlay = SnippetSuggestionOverlay(this, onClosed = ::closeSuggestions, onSelected = ::insertSuggestion)
        ThemePreferences.init(this)
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(preferencesListener)
        getSharedPreferences("theme_prefs", Context.MODE_PRIVATE).registerOnSharedPreferenceChangeListener(preferencesListener)
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)

        // Load snippets into cache
        serviceScope.launch {
            repository.getEnabledSnippets().collect { snippets ->
                val (index, ranked) = withContext(Dispatchers.Default) {
                    val index = java.util.TreeMap<String, Snippet>(String.CASE_INSENSITIVE_ORDER)
                    // Several snippets may share a trigger. Space-expansion uses the
                    // most recently edited one, so the result never depends on row order.
                    snippets.sortedByDescending { it.updatedAt }.forEach { index.putIfAbsent(it.trigger, it) }
                    index to SnippetSuggestionMatcher.ranked(snippets)
                }
                byTrigger = index
                rankedSuggestions = ranked
                // Invalidate a visible candidate if it was edited or disabled.
                dismissSuggestions()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!isServiceEnabled(this)) {
            dismissSuggestions()
            return
        }

        // An accessibility overlay belongs to the current app window only. Close it
        // only after confirming the active input window really changed. Samsung emits
        // delayed window-state events for the overlay and IME themselves, so an event
        // alone must never be treated as proof that the user changed apps.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            if (suggestionTarget != null && transitionCheck?.isActive != true) {
                transitionCheck = serviceScope.launch {
                    delay(120)
                    validateSuggestionTarget()
                }
            }
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
            val target = suggestionTarget ?: return
            if (!target.node.refresh() || !target.node.isFocused) {
                dismissSuggestions()
            } else if (inputRefreshJob?.isActive == true) {
                // A queued selection event can still contain the cursor from before typing.
                return
            } else if (target.node.textSelectionStart != target.node.textSelectionEnd) {
                dismissSuggestions()
            } else if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED) {
                val text = target.node.text?.toString().orEmpty()
                val token = SnippetSuggestionMatcher.tokenAtCursor(text, target.node.textSelectionStart)
                // Selection may arrive before the corresponding typing event.
                if (text != target.text || token != target.token) dismissSuggestions()
            }
            return
        }

        // Text changes are the only events that can create or refresh suggestions.
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return

        val source = event.source ?: return

        try {
            // Keyboard candidate labels and background fields also emit text events.
            if (!source.isEditable || !source.isFocused) return
            if (source.isPassword || source.packageName == packageName) {
                lastExpansion = null
                suppression = null
                dismissSuggestions()
                return
            }
            inputRefreshJob?.cancel()
            inputRefreshJob = null
            val nodeText = source.text?.toString().orEmpty()
            val eventText = event.text.firstOrNull()?.toString()
            val before = event.beforeText?.toString()
            val currentText = if (eventText != null && (nodeText == before || nodeText == eventText) && SuggestionInputCursor.changeEnd(eventText,
                    before, event.fromIndex, event.addedCount, event.removedCount) != null) eventText else nodeText

            // Empty Android editors can expose the hint as both node.text and event.text.
            if (source.isShowingHintText || (before != null && before.isNotEmpty() &&
                event.fromIndex == 0 && event.removedCount == before.length && event.addedCount == 0)) {
                lastExpansion = null
                suppression = null
                dismissSuggestions()
                return
            }
            // A bulk clear or a different editor must not resurrect a previous shortcut.
            lastExpansion?.let { history ->
                if (source != history.field || currentText.isEmpty() ||
                    (before != null && before != history.textBeforeTrigger + history.expansion &&
                        currentText != history.textBeforeTrigger + history.expansion)) {
                    lastExpansion = null
                }
            }
            if (shouldUndoExpansion(currentText)) {
                undoExpansion(source)
                return
            }

            val historyBefore = lastExpansion
            val fullExpandedText = historyBefore?.let { it.textBeforeTrigger + it.expansion }

            when {
                // Our own ACTION_SET_TEXT echo right after an expansion. Ignore it so
                // we neither re-expand the result nor disturb the undo history.
                fullExpandedText != null && currentText == fullExpandedText -> dismissSuggestions()

                // Text ends with a space: candidate for expansion.
                currentText.endsWith(" ") && currentText.isNotEmpty() -> {
                    dismissSuggestions()
                    val literal = suppression?.let {
                        it.field == source && ExpansionGate.isSuppressed(currentText, it.text)
                    } == true
                    suppression = null
                    if (!literal && ExpansionGate.typedTrailingSpace(currentText, before, event.fromIndex,
                            event.addedCount, event.removedCount) &&
                        !applySmartPunctuationSpacing(source, currentText)) {
                        processTextForExpansion(source, currentText)
                    }
                }

                else -> {
                    if (suppression?.text != currentText) suppression = null
                    val cursor = SuggestionInputCursor.resolve(currentText, event.beforeText?.toString(),
                        event.fromIndex, event.addedCount, event.removedCount,
                        source.textSelectionStart, source.textSelectionEnd)
                    // An IME can announce a replacement before the editor commits it.
                    // Do not show a longer event token over a shorter live field.
                    if (currentText != nodeText || (eventText != null && eventText != nodeText)) {
                        dismissSuggestions()
                    } else {
                        updateSuggestions(source, currentText, cursor)
                    }
                    scheduleInputRefresh(source, currentText)
                }
            }

            // Once the user edits past the freshly-inserted expansion, the undo
            // history is stale; drop it so it can't mis-fire on a later edit. Skip
            // this when the block above just recorded a new expansion.
            if (lastExpansion === historyBefore) {
                lastExpansion?.let { history ->
                    if (ExpansionUndo.isHistoryStale(currentText, history.textBeforeTrigger, history.expansion)) {
                        lastExpansion = null
                    }
                }
            }

        } catch (e: Exception) {
            // Silently handle errors to avoid service crashes
        } finally {
            source.recycle()
        }
    }

    private fun scheduleInputRefresh(source: AccessibilityNodeInfo, expectedText: String) {
        if (!arePartialSuggestionsEnabled(this)) return
        val node = AccessibilityNodeInfo.obtain(source)
        // Two bounded retries cover composing IMEs; never a persistent typing timer.
        inputRefreshJob = serviceScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                for (pause in listOf(60L, 120L)) {
                    delay(pause)
                    if (!node.refresh() || !node.isFocused || !node.isVisibleToUser ||
                        node.isPassword || node.isShowingHintText || node.text?.toString() != expectedText || (keyboardWasVisible && visibleKeyboardTop() == null)) {
                        dismissSuggestions(cancelPendingInput = false)
                        return@launch
                    }
                    val activeApp = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
                    if (activeApp != null && activeApp.id != node.windowId) return@launch
                    updateSuggestions(node, expectedText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                dismissSuggestions()
            } finally {
                node.recycle()
            }
        }
    }

    private fun updateSuggestions(source: AccessibilityNodeInfo, text: String, cursorOverride: Int? = null) {
        if (!arePartialSuggestionsEnabled(this) || !source.isEditable || !source.isFocused || !source.isVisibleToUser ||
            source.isPassword || source.isShowingHintText || (cursorOverride == null && source.textSelectionStart != source.textSelectionEnd)) {
            dismissSuggestions(cancelPendingInput = false)
            return
        }

        val cursor = cursorOverride ?: source.textSelectionStart.takeIf { it in 0..text.length }
            ?: run { dismissSuggestions(cancelPendingInput = false); return }
        val token = SnippetSuggestionMatcher.tokenAtCursor(text, cursor)
        if (token == null) {
            dismissSuggestions(cancelPendingInput = false)
            return
        }

        closedWord?.let { closed ->
            if (closed.field == source && closed.start == token.start &&
                token.value.startsWith(closed.value, ignoreCase = true)) {
                dismissSuggestions(cancelPendingInput = false)
                return
            }
            closedWord = null
        }

        val minimum = getPartialSuggestionsMinLength(this)
        val liveCursor = source.textSelectionStart
        if (cursorOverride != null && liveCursor in 0 until cursor &&
            SnippetSuggestionMatcher.tokenAtCursor(text, liveCursor)?.let {
                SnippetSuggestionMatcher.meetsMinimum(it.value, minimum)
            } != true) {
            dismissSuggestions(cancelPendingInput = false)
            return
        }
        // The IME retries the same token during composition. Only narrow a complete result set.
        val previous = suggestionTarget
        val limit = getPartialSuggestionsMaxResults(this)
        val base = if (previous != null && previous.matches.size < limit &&
            token.value.startsWith(previous.token.value, ignoreCase = true)) previous.matches else rankedSuggestions
        val matches = if (previous != null && previous.token == token &&
            previous.text == text && SnippetSuggestionMatcher.meetsMinimum(token.value, minimum)) previous.matches
        else SnippetSuggestionMatcher.findRanked(
            snippets = base,
            token = token.value,
            minimumLength = minimum,
            maximumResults = limit
        )
        if (matches.isEmpty()) {
            dismissSuggestions(cancelPendingInput = false)
            return
        }

        replaceSuggestionTarget(AccessibilityNodeInfo.obtain(source), token, matches, text)
        val bounds = Rect().also(source::getBoundsInScreen)
        suggestionOverlay.show(
            matches,
            bounds,
            getSuggestionMenuLayout(this),
            getSuggestionColorMode(this),
            visibleKeyboardTop(),
            getSuggestionResultColor(this),
            getCustomResultColor(this), token.value,
            capped = limit != Int.MAX_VALUE && matches.size >= limit
        )
        if (!suggestionOverlay.isShowing) { dismissSuggestions(); return }
        verifySuggestionWindowAfterTransition()
    }

    private fun visibleKeyboardTop(visibleWindows: List<AccessibilityWindowInfo> = windows): Int? {
        var top: Int? = null
        val bounds = Rect()
        for (window in visibleWindows) {
            if (window.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            window.getBoundsInScreen(bounds)
            if (!bounds.isEmpty) top = minOf(top ?: bounds.top, bounds.top)
        }
        return top
    }

    private fun verifySuggestionWindowAfterTransition() {
        if (suggestionTarget == null || activeWindowCheck?.isActive == true) return
        keyboardWasVisible = visibleKeyboardTop() != null
        activeWindowCheck = serviceScope.launch {
          // A bounded-lifetime observer: only alive while the picker has a target.
          // Overlay-generated window events must not restart this timer indefinitely.
          while (isActive && suggestionTarget != null) {
            delay(500)
            validateSuggestionTarget()
          }
        }
    }

    private fun validateSuggestionTarget() {
        try {
            val target = suggestionTarget ?: return
            val visibleWindows = windows
            val keyboardTop = visibleKeyboardTop(visibleWindows)
            if (keyboardTop != null) keyboardWasVisible = true
            val activeApplication = visibleWindows.firstOrNull {
                it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive
            }
            if (!isServiceEnabled(this@TextExpansionService) ||
                !arePartialSuggestionsEnabled(this@TextExpansionService) ||
                (keyboardWasVisible && keyboardTop == null) ||
                !target.node.refresh() || !target.node.isFocused || !target.node.isVisibleToUser ||
                target.node.isPassword || target.node.isShowingHintText || !target.node.isEditable ||
                (activeApplication != null && activeApplication.id != target.node.windowId)) {
                dismissSuggestions()
                return
            }
            // Follow a field that moves when the keyboard resizes or the app scrolls.
            val live = target.node.text?.toString()
            if (live != target.text || target.node.textSelectionStart != target.node.textSelectionEnd ||
                SnippetSuggestionMatcher.tokenAtCursor(live, target.node.textSelectionStart) != target.token ||
                !SnippetSuggestionMatcher.meetsMinimum(target.token.value, getPartialSuggestionsMinLength(this))) {
                dismissSuggestions()
                return
            }
            val bounds = Rect().also(target.node::getBoundsInScreen)
            suggestionOverlay.show(target.matches, bounds,
                getSuggestionMenuLayout(this), getSuggestionColorMode(this), keyboardTop,
                getSuggestionResultColor(this), getCustomResultColor(this), target.token.value,
                capped = getPartialSuggestionsMaxResults(this).let { it != Int.MAX_VALUE && target.matches.size >= it })
            if (!suggestionOverlay.isShowing) dismissSuggestions()
        } catch (_: Exception) {
            // A target can disappear between a window snapshot and a node refresh.
            dismissSuggestions()
        }
    }

    private fun insertSuggestion(snippet: Snippet) {
        val target = suggestionTarget ?: return
        inputRefreshJob?.cancel()
        inputRefreshJob = null
        activeWindowCheck?.cancel()
        activeWindowCheck = null
        transitionCheck?.cancel()
        transitionCheck = null
        suggestionOverlay.dismiss()

        try {
            val activeApp = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive }
            if (activeApp != null && activeApp.id != target.node.windowId) return
            if (!isServiceEnabled(this) || !arePartialSuggestionsEnabled(this) ||
                !target.node.refresh() || !target.node.isFocused || !target.node.isVisibleToUser ||
                target.node.isPassword || target.node.isShowingHintText || !target.node.isEditable || snippet !in target.matches ||
                target.node.textSelectionStart != target.node.textSelectionEnd) return
            val currentText = target.node.text?.toString() ?: return
            if (currentText != target.text || target.node.textSelectionStart != target.token.end) return
            val currentToken = SnippetSuggestionMatcher.tokenAtCursor(
                currentText,
                target.node.textSelectionStart.takeIf { it in 0..currentText.length } ?: target.token.end
            ) ?: return

            // Refuse to write if the app changed the field while the overlay was visible.
            if (currentToken.start != target.token.start ||
                !currentToken.value.equals(target.token.value, ignoreCase = false)
            ) return

            val expansion = SnippetProcessor.process(snippet.expansion)
            val newText = currentText.replaceRange(currentToken.start, currentToken.end, expansion)
            val newCursor = currentToken.start + expansion.length
            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            if (target.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
                arguments.clear()
                arguments.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                arguments.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
                target.node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, arguments)

                if (currentToken.end == currentText.length) {
                    lastExpansion = ExpansionHistory(
                        trigger = currentToken.value,
                        expansion = expansion,
                        textBeforeTrigger = currentText.substring(0, currentToken.start),
                        field = AccessibilityNodeInfo(target.node)
                    )
                }
            }
        } catch (_: Exception) {
            // The target app may invalidate its accessibility node at any time.
        } finally {
            clearSuggestionTarget()
        }
    }

    private fun closeSuggestions() {
        val target = suggestionTarget
        if (target != null) {
            closedWord = ClosedWord(AccessibilityNodeInfo(target.node), target.token.start, target.token.value)
        }
        dismissSuggestions()
    }

    private fun replaceSuggestionTarget(node: AccessibilityNodeInfo, token: TypedToken, matches: List<Snippet>, text: String) {
        clearSuggestionTarget()
        suggestionTarget = SuggestionTarget(node, token, text, matches)
    }

    private fun clearSuggestionTarget() {
        suggestionTarget?.node?.recycle()
        suggestionTarget = null
    }

    private fun dismissSuggestions(cancelPendingInput: Boolean = true) {
        if (cancelPendingInput) {
            inputRefreshJob?.cancel()
            inputRefreshJob = null
        }
        transitionCheck?.cancel()
        transitionCheck = null
        activeWindowCheck?.cancel()
        activeWindowCheck = null
        keyboardWasVisible = false
        if (::suggestionOverlay.isInitialized) suggestionOverlay.dismiss()
        clearSuggestionTarget()
    }

    private fun shouldUndoExpansion(currentText: String): Boolean {
        val history = lastExpansion ?: return false
        return ExpansionUndo.shouldUndo(currentText, history.textBeforeTrigger, history.expansion)
    }

    private fun undoExpansion(source: AccessibilityNodeInfo) {
        val history = lastExpansion ?: return

        try {
            // Restore the original trigger text
            val restoredText = history.textBeforeTrigger + history.trigger

            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, restoredText)
            }

            if (!source.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return

            // Move cursor to the end
            arguments.clear()
            arguments.putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,
                restoredText.length
            )
            arguments.putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                restoredText.length
            )
            source.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, arguments)

            // Clear the undo history after using it, and keep the restored word literal.
            lastExpansion = null
            suppression = Suppression(AccessibilityNodeInfo(source), restoredText)
        } catch (e: Exception) {
            // Silently handle errors
        }
    }

    /**
     * Fixes text like "how are you ? " (space typed before punctuation, e.g. via the
     * keyboard's long-press symbol popup) into "how are you? " by moving the space(s)
     * from before the punctuation to after it. Returns true if a fix was applied.
     */
    private fun applySmartPunctuationSpacing(source: AccessibilityNodeInfo, text: String): Boolean {
        if (!isSmartPunctuationEnabled(this)) return false

        val beforeTrailingSpace = text.dropLast(1)
        val punct = beforeTrailingSpace.lastOrNull() ?: return false
        val punctuationChars = parseSmartPunctuationChars(getSmartPunctuationCharsRaw(this))
        if (punct !in punctuationChars) return false

        val punctIndex = beforeTrailingSpace.length - 1
        var spaceStart = punctIndex
        while (spaceStart > 0 && beforeTrailingSpace[spaceStart - 1] == ' ') spaceStart--
        val spacesBeforePunct = punctIndex - spaceStart
        if (spacesBeforePunct == 0) return false

        val trigger = " ".repeat(spacesBeforePunct) + punct
        val expansion = "$punct "

        expandText(source, text, trigger, expansion)
        return true
    }

    private fun processTextForExpansion(source: AccessibilityNodeInfo, text: String) {
        // Inspect only the token immediately before the newly typed space.
        val lastWord = SnippetSuggestionMatcher.tokenAtCursor(text, text.lastIndex)?.value ?: return
        val matchingSnippet = byTrigger[lastWord] ?: return

        // Process dynamic placeholders
        val processedExpansion = SnippetProcessor.process(matchingSnippet.expansion)

        // Perform the expansion
        expandText(source, text, lastWord, processedExpansion)
    }

    private fun expandText(
        source: AccessibilityNodeInfo,
        currentText: String,
        trigger: String,
        expansion: String
    ) {
        try {
            // Remove the trigger word and the trailing space
            val textBeforeTrigger = currentText.dropLast(trigger.length + 1)
            val newText = textBeforeTrigger + expansion

            // Set the new text using ACTION_SET_TEXT
            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }

            if (!source.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return
            lastExpansion = ExpansionHistory(trigger, expansion, textBeforeTrigger, AccessibilityNodeInfo(source))

            // Move cursor to the end
            arguments.clear()
            arguments.putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT,
                newText.length
            )
            arguments.putInt(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT,
                newText.length
            )
            source.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, arguments)

        } catch (e: Exception) {
            // Silently handle errors
        }
    }

    override fun onInterrupt() {
        lastExpansion = null
        suppression = null
        dismissSuggestions()
    }

    override fun onDestroy() {
        dismissSuggestions()
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(preferencesListener)
        getSharedPreferences("theme_prefs", Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(preferencesListener)
        unregisterReceiver(screenOffReceiver)
        super.onDestroy()
        serviceScope.cancel()
    }
}

enum class SuggestionMenuLayout(val title: String) {
    CARD_GRID("Card Grid"), NUMBER_STRIP("Number Strip"), LIST("Quick Dock"), FULL("Full list")
}
enum class SuggestionColorMode { AUTO, DARK, LIGHT }

/**
 * Pure decision logic for "delete right after an expansion reverts it back to the
 * trigger". Kept separate from the service so it can be unit tested without an
 * Android runtime.
 *
 * The state we compare against is the text the service inserted:
 * `textBeforeTrigger + expansion` (expansion already has its dynamic placeholders
 * resolved).
 */
/** Pure checks for whether a text event should trigger an expansion. */
internal object ExpansionGate {
    /**
     * True only when the newest edit put a space at the very end of the field.
     * Deleting inside the text, pasting in the middle, or moving the cursor must not
     * expand a trigger that only happens to sit before an old trailing space.
     * When the event carries no usable range, keep the old behaviour: the cursor is
     * not a safe fallback because editors often report it before the new character.
     */
    fun typedTrailingSpace(text: String, before: String?, from: Int, added: Int, removed: Int): Boolean {
        if (!text.endsWith(' ')) return false
        if (added == 0 && removed > 0) return false
        val end = SuggestionInputCursor.changeEnd(text, before, from, added, removed) ?: return true
        return added > 0 && end == text.length
    }

    /**
     * After backspace restores a trigger, the user clearly wants the literal word.
     * The next space right after it must not expand it again.
     */
    fun isSuppressed(text: String, suppressedText: String?): Boolean =
        suppressedText != null && text == "$suppressedText "
}

internal object ExpansionUndo {

    /**
     * True when [currentText] looks like the user just deleted into the
     * freshly-inserted expansion (any number of characters), so it should be
     * reverted to the trigger.
     *
     * We deliberately do not require exactly one character to have been removed:
     * dynamic expansions contain punctuation and digits (e.g. "2026-08-26") and the
     * keyboard, which never saw the programmatic insert, often removes a whole chunk
     * on a single backspace.
     */
    fun shouldUndo(currentText: String, textBeforeTrigger: String, expansion: String): Boolean {
        val fullExpandedText = textBeforeTrigger + expansion
        return currentText.isNotEmpty() && currentText.length < fullExpandedText.length &&
            currentText.startsWith(textBeforeTrigger) &&
            fullExpandedText.startsWith(currentText)
    }

    /**
     * True when the user has moved on from the expansion (typed more text, or edited
     * it into something that is no longer a prefix of what we inserted). The undo
     * history is stale at that point and should be discarded so it can't mis-fire
     * on an unrelated later edit.
     *
     * Note: the exact-match case (`currentText == fullExpandedText`) is treated as
     * "not stale" so the history survives our own ACTION_SET_TEXT echo event.
     */
    fun isHistoryStale(currentText: String, textBeforeTrigger: String, expansion: String): Boolean {
        val fullExpandedText = textBeforeTrigger + expansion
        return currentText != fullExpandedText && !fullExpandedText.startsWith(currentText)
    }
}
