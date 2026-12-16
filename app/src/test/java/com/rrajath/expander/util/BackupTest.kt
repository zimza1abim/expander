package com.rrajath.expander.util

import com.google.gson.Gson
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.data.newSnippets
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun roundTrip() {
        val row = Snippet(42, "인사", "안녕\n😀", false, 11, 22, alias = "인사말")
        val json = Gson().toJson(listOf(row))
        assertEquals(listOf(row.copy(id = 0)), ImportExportManager.decode(json.reader()))
    }

    @Test fun handWrittenFileUsesSafeDefaults() {
        val row = ImportExportManager.decode("""[{"trigger":" sig ","expansion":"Best","alias":""}]""".reader()).single()
        assertEquals("sig", row.trigger)
        assertTrue(row.isEnabled)
        assertNull(row.alias)
        assertTrue(row.createdAt > 0)
    }

    @Test fun mergeIsRepeatableAndKeepsAlternatives() {
        val old = Snippet(1, "AB", "one")
        val incoming = listOf(old.copy(trigger = "ab"), old.copy(expansion = "two"))
        val added = newSnippets(listOf(old), incoming + incoming)
        assertEquals(listOf(incoming.last().copy(id = 0)), added)
        assertTrue(newSnippets(listOf(old) + added, incoming).isEmpty())
    }

    @Test fun rejectsBrokenFiles() {
        listOf("null", "[{}]", "[", "[] []", """[{"trigger":"a b","expansion":"c"}]""", """[{"trigger":"a","expansion":false}]""",
            """[{"trigger":"a","expansion":"b"},{}]""").forEach { input ->
            assertThrows(Exception::class.java) { ImportExportManager.decode(input.reader()) }
        }
    }
}
