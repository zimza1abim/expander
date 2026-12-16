package com.rrajath.expander.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SnippetDao {
    @Query("SELECT * FROM snippets ORDER BY updatedAt DESC")
    fun getAllSnippets(): Flow<List<Snippet>>

    @Query("SELECT * FROM snippets WHERE isEnabled = 1")
    fun getEnabledSnippets(): Flow<List<Snippet>>

    @Query("SELECT * FROM snippets WHERE id = :id")
    suspend fun getSnippetById(id: Long): Snippet?

    @Query("SELECT * FROM snippets WHERE alias LIKE '%' || :query || '%' OR trigger LIKE '%' || :query || '%' OR expansion LIKE '%' || :query || '%' ORDER BY updatedAt DESC")
    fun searchSnippets(query: String): Flow<List<Snippet>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snippet: Snippet): Long

    @Query("SELECT * FROM snippets ORDER BY id")
    suspend fun snapshot(): List<Snippet>

    @Insert
    suspend fun insertAll(rows: List<Snippet>)

    @Transaction
    suspend fun restore(rows: List<Snippet>): Int {
        val additions = newSnippets(snapshot(), rows)
        insertAll(additions)
        return additions.size
    }

    @Update
    suspend fun update(snippet: Snippet)

    @Delete
    suspend fun delete(snippet: Snippet)

    @Query("DELETE FROM snippets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM snippets")
    suspend fun deleteAll()
}

// A trigger may offer several expansions. Preserve distinct choices.
internal fun newSnippets(existing: List<Snippet>, incoming: List<Snippet>): List<Snippet> {
    val seen = java.util.TreeMap<String, MutableSet<String>>(String.CASE_INSENSITIVE_ORDER)
    fun add(row: Snippet) = seen.getOrPut(row.trigger) { hashSetOf() }.add(row.expansion)
    existing.forEach { add(it) }
    return incoming.filter(::add).map { it.copy(id = 0) }
}
