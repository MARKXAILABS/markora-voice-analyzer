package com.markxailabs.markora.spike

import androidx.room3.useReaderConnection
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-24 FTS5 trigram checks a-i. One body, run by TrigramJvmTest (desktop JVM) and
 * TrigramDeviceTest (Android device), both on BundledSQLiteDriver. Kept as regression tests (D-27).
 * Corpus is synthetic (C-01 privacy): never operator transcript text.
 */
abstract class TrigramChecks {
    abstract fun newDb(): SpikeDatabase

    private val corpus = listOf(
        SpikeSegmentFts(1, "Please send the phone number by Monday"),
        SpikeSegmentFts(2, "कल सुबह मीटिंग में बजट पर चर्चा होगी"),
        SpikeSegmentFts(3, "मेरा phone number है नौ आठ सात"),
        SpikeSegmentFts(4, "mera phone number hai"),
    )

    private fun withDb(block: suspend (SpikeDatabase) -> Unit) = runTest {
        val db = newDb()
        try {
            db.dao().insert(corpus)
            block(db)
        } finally {
            db.close()
        }
    }

    private suspend fun SpikeDatabase.column(sql: String, col: String, bind: String? = null): List<String> =
        useReaderConnection { conn ->
            conn.usePrepared(sql) { st ->
                bind?.let { st.bindText(1, it) }
                val i = st.getColumnNames().indexOf(col)
                buildList { while (st.step()) add(st.getText(i)) }
            }
        }

    @Test fun a_phone() = withDb { assertEquals(listOf(1L, 3L, 4L), it.dao().match("phone")) }

    @Test fun b_phoneUpper() = withDb { assertEquals(listOf(1L, 3L, 4L), it.dao().match("PHONE")) }

    @Test fun c_devanagariWord() = withDb { assertEquals(listOf(2L), it.dao().match("मीटिंग")) }

    @Test fun d_devanagariMidSentence() = withDb { assertEquals(listOf(2L), it.dao().match("बजट")) }

    @Test fun e_latinInsideDevanagariRow() = withDb { assertEquals(listOf(1L, 3L, 4L), it.dao().match("number")) }

    // Limit: trigram needs >= 3 codepoints; हो is 2 (ह + ो), so MATCH finds nothing.
    @Test fun f_underThreeCodepoints() = withDb {
        val rows = it.dao().match("हो")
        println("FTS-FACT f: MATCH 'हो' (2 codepoints) -> rows=$rows")
        assertEquals(emptyList(), rows)
    }

    // Fallback for < 3-codepoint terms: LIKE still finds है (2 codepoints) in row 3.
    @Test fun g_likeFallback() = withDb { db ->
        val rows = db.dao().like("है")
        val plan = db.column(
            "EXPLAIN QUERY PLAN SELECT rowid FROM SpikeSegmentFts WHERE text LIKE '%' || ? || '%' ORDER BY rowid",
            "detail",
            bind = "है",
        )
        println("FTS-FACT g: LIKE '%है%' -> rows=$rows count=${rows.size}; EXPLAIN QUERY PLAN=$plan")
        assertEquals(listOf(3L), rows)
    }

    // Limit: romanised 'mera' does not reach Devanagari मेरा (row 3); semantic search bridges it (Phase 6).
    @Test fun h_romanisedVsDevanagari() = withDb {
        val rows = it.dao().match("mera")
        println("FTS-FACT h: MATCH 'mera' -> rows=$rows (row 3 Devanagari मेरा not hit)")
        assertEquals(listOf(4L), rows)
    }

    @Test fun i_fts5CompiledIn() = withDb { db ->
        val version = db.column("SELECT sqlite_version() AS v", "v").single()
        val options = db.column("PRAGMA compile_options", "compile_options")
        val fts5 = options.firstOrNull { it == "ENABLE_FTS5" }
        println("FTS-FACT i: sqlite_version=$version; compile_options has ${fts5 ?: "NO ENABLE_FTS5"} (${options.size} options)")
        assertTrue(fts5 != null, "ENABLE_FTS5 missing from compile_options: $options")
    }
}
