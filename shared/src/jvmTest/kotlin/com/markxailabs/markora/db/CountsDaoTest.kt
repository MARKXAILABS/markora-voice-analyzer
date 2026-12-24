package com.markxailabs.markora.db

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Sync details counts are DB queries (C-07, D-06): a seeded mix of this account's Plaud rows (safe, lost, not yet
 * downloaded, no longer listed, duplicates), another account's rows and imports. Every expected number is counted
 * in the test from the seed itself, never typed.
 */
class CountsDaoTest {
    private data class Seed(
        val id: String,
        val account: String?,
        val kind: SourceKind,
        val blob: String? = null,
        val gone: Boolean = false,
        val duplicateOf: String? = null,
    )

    @Test
    fun countsMatchTheSeed() = runBlocking {
        val db = openVaultDatabase(createTempDirectory("counts").resolve("vault.db"))
        try {
            val me = "acc-me"
            val other = "acc-other"
            for (a in listOf(me, other)) db.sourceAccountDao().insertIgnore(SourceAccountEntity(a, "PLAUD", "ext-$a", null, 1, null))
            val blobs = mapOf("present1" to null, "present2" to null, "present3" to null, "lost1" to 5L)
            for ((name, lost) in blobs) {
                val sha = name.padEnd(64, 'x')
                db.audioBlobDao().insertIgnore(AudioBlobEntity(sha, "0".repeat(32), 1, "ogg", "audio/ogg", null, "UNCHECKED", 1, "SHA", null, null, lost))
            }
            fun sha(name: String?) = name?.padEnd(64, 'x')
            val seed = listOf(
                Seed("r1", me, SourceKind.PLAUD, blob = "present1"),
                Seed("r2", me, SourceKind.PLAUD, blob = "lost1"), // file lost: not safe
                Seed("r3", me, SourceKind.PLAUD), // not downloaded yet
                Seed("r4", me, SourceKind.PLAUD, blob = "present2", gone = true), // no longer listed, still safe
                Seed("r5", me, SourceKind.PLAUD, gone = true),
                Seed("r6", me, SourceKind.PLAUD, blob = "present1", duplicateOf = "r1"), // same bytes as r1
                Seed("r7", me, SourceKind.PLAUD, blob = "present3", duplicateOf = "r1", gone = true),
                Seed("o1", other, SourceKind.PLAUD, blob = "present3"), // another account
                Seed("o2", other, SourceKind.PLAUD, gone = true),
                Seed("i1", null, SourceKind.IMPORT, blob = "present2"), // an import
            )
            for (s in seed) {
                db.recordingDao().insertIgnore(
                    RecordingEntity(
                        id = s.id, sourceKind = s.kind.name, sourceAccountId = s.account, sourceKey = "key-${s.id}", title = "t",
                        userTitle = null, userTitleHlc = null, recordedAtMs = 1, durationMs = null, audioVariant = null,
                        audioSha256 = sha(s.blob), duplicateOfId = s.duplicateOf, folderId = null, folderHlc = null,
                        sourceUpdatedAtMs = null, sourceSchemaVersion = null, sourceMetaJson = null, plaudContentTypes = null,
                        missedListCount = if (s.gone) 2 else 0, remoteGoneAtMs = if (s.gone) 9 else null, discoveredAtMs = 1,
                    ),
                )
            }
            db.syncStateDao().upsert(SyncStateEntity(me, 1, 2, "OK", 12, 12, null, null))

            val mine = seed.filter { it.account == me && it.kind == SourceKind.PLAUD }
            val expected = PlaudCounts(
                inLibrary = mine.count { !it.gone },
                safe = mine.count { it.blob != null && blobs.getValue(it.blob) == null },
                noLongerListed = mine.count { it.gone },
                duplicatesHidden = mine.count { it.duplicateOf != null },
            )
            assertEquals(PlaudCounts(inLibrary = 4, safe = 4, noLongerListed = 3, duplicatesHidden = 2), expected) // the seed is what it says
            assertEquals(expected, db.recordingDao().observePlaudCounts(me).first())
            assertEquals(12, db.syncStateDao().get(me)?.lastRemoteCount, "Plaud total is the last complete list's count")

            val theirs = seed.filter { it.account == other }
            assertEquals(
                PlaudCounts(theirs.count { !it.gone }, theirs.count { it.blob != null }, theirs.count { it.gone }, 0),
                db.recordingDao().observePlaudCounts(other).first(),
            )
            assertEquals(PlaudCounts(0, 0, 0, 0), db.recordingDao().observePlaudCounts("acc-none").first())
        } finally {
            db.close()
        }
    }
}
