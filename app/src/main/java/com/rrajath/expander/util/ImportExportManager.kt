package com.rrajath.expander.util

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.rrajath.expander.data.AppDatabase
import com.rrajath.expander.data.newSnippets
import java.io.Reader
import com.rrajath.expander.data.Snippet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

object ImportExportManager {

    private val gson = Gson()

    data class Preview(val rows: List<Snippet>, val skipped: Int)

    internal fun decode(input: Reader): List<Snippet> {
        val reader = JsonReader(input).apply { strictness = Strictness.STRICT }
        val rows = mutableListOf<Snippet>()
        reader.beginArray()
        while (reader.hasNext()) {
            val item: com.google.gson.JsonObject = gson.fromJson(reader, com.google.gson.JsonObject::class.java)
            fun string(key: String): String {
                val field = item.get(key)
                require(field != null && field.isJsonPrimitive && field.asJsonPrimitive.isString)
                return field.asString
            }
            val trigger = string("trigger").trim()
            val expansion = string("expansion")
            require(trigger.isNotEmpty() && trigger.none { it.isWhitespace() } && expansion.isNotEmpty())
            val alias = item.get("alias")?.takeUnless { it.isJsonNull }?.let {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isString)
                it.asString.trim().ifEmpty { null }
            }
            val enabled = item.get("isEnabled")?.let {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isBoolean)
                it.asBoolean
            }
            fun time(key: String): Long? = item.get(key)?.takeIf {
                it.isJsonPrimitive && it.asJsonPrimitive.isNumber
            }?.asLong?.takeIf { it > 0 }
            // Build the row explicitly. Gson skips Kotlin defaults, so a hand-written
            // file without "isEnabled" used to import every snippet switched off.
            val now = System.currentTimeMillis()
            val created = time("createdAt") ?: now
            rows.add(Snippet(trigger = trigger, expansion = expansion, isEnabled = enabled ?: true,
                createdAt = created, updatedAt = time("updatedAt") ?: created, alias = alias))
        }
        reader.endArray()
        require(reader.peek() == JsonToken.END_DOCUMENT)
        return rows
    }

    /**
     * Export snippets to a JSON file
     */
    suspend fun exportSnippets(
        context: Context,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val snippets = AppDatabase.getDatabase(context).snippetDao().snapshot()
            context.contentResolver.openOutputStream(uri, "wt")?.use { outputStream ->
                OutputStreamWriter(outputStream).use { writer ->
                    gson.toJson(snippets, writer)
                }
            } ?: throw Exception("Failed to open output stream")
            Result.success(snippets.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Import snippets from a JSON file
     */
    suspend fun importSnippets(
        context: Context,
        uri: Uri
    ): Result<Preview> = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { reader ->
                    val rows = decode(reader)
                    val current = AppDatabase.getDatabase(context).snippetDao().snapshot()
                    val additions = newSnippets(current, rows)
                    Result.success(Preview(additions, rows.size - additions.size))
                }
            } ?: throw Exception("Failed to open input stream")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Create a default filename for export
     */
    fun getDefaultExportFilename(): String {
        val timestamp = System.currentTimeMillis()
        return "expander_snippets_$timestamp.json"
    }
}
