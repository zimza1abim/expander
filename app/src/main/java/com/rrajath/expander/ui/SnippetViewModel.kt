package com.rrajath.expander.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rrajath.expander.data.AppDatabase
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.data.SnippetRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers

enum class SnippetSortMode { RECENTLY_ADDED, NAME }

class SnippetViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SnippetRepository(AppDatabase.getDatabase(application).snippetDao())
    private val prefs = application.getSharedPreferences("library", 0)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()
    private val _sortMode = MutableStateFlow(if (prefs.getBoolean("byName", false)) SnippetSortMode.NAME else SnippetSortMode.RECENTLY_ADDED)
    val sortMode: StateFlow<SnippetSortMode> = _sortMode.asStateFlow()

    // Sort once per database or sort change. Searching never reloads Room.
    private val sorted = combine(repository.getAllSnippets(), _sortMode) { rows, mode ->
        when (mode) {
            SnippetSortMode.RECENTLY_ADDED -> rows.sortedByDescending { it.createdAt }
            SnippetSortMode.NAME -> rows.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.trigger })
        }
    }

    val snippets: StateFlow<List<Snippet>> = combine(sorted, _searchQuery) { rows, query ->
        if (query.isEmpty()) rows else rows.filter {
            it.trigger.contains(query, true) || it.alias?.contains(query, true) == true ||
                it.expansion.contains(query, true)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSortMode(mode: SnippetSortMode) {
        prefs.edit().putBoolean("byName", mode == SnippetSortMode.NAME).apply()
        _sortMode.value = mode
    }

    fun insertSnippet(trigger: String, expansion: String, alias: String? = null, onComplete: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val snippet = Snippet(
                trigger = trigger,
                expansion = expansion,
                alias = alias,
                isEnabled = true
            )
            val id = repository.insert(snippet)
            onComplete(id)
        }
    }

    fun updateSnippet(snippet: Snippet, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val updatedSnippet = snippet.copy(updatedAt = System.currentTimeMillis())
            repository.update(updatedSnippet)
            onComplete()
        }
    }

    fun deleteSnippet(snippet: Snippet) {
        viewModelScope.launch {
            repository.delete(snippet)
        }
    }

    /** Puts a just-deleted row back with its id and dates, for the Undo snackbar. */
    fun restoreSnippet(snippet: Snippet) {
        viewModelScope.launch {
            repository.insert(snippet)
        }
    }

    fun getSnippetById(id: Long, onResult: (Snippet?) -> Unit) {
        viewModelScope.launch {
            val snippet = repository.getSnippetById(id)
            onResult(snippet)
        }
    }

    fun toggleSnippetEnabled(snippet: Snippet) {
        viewModelScope.launch {
            val updated = snippet.copy(
                isEnabled = !snippet.isEnabled,
                updatedAt = System.currentTimeMillis()
            )
            repository.update(updated)
        }
    }
}
