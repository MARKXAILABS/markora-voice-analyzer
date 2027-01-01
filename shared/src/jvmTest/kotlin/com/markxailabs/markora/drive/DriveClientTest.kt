package com.markxailabs.markora.drive

import com.markxailabs.markora.AppConfig
import com.markxailabs.markora.core.AppLog
import com.markxailabs.markora.fakes.FakeAuthBrowser
import com.markxailabs.markora.fakes.FakeDrive
import com.markxailabs.markora.fakes.FakeNet
import com.markxailabs.markora.fakes.FakePlaud
import com.markxailabs.markora.fakes.FakeS3
import com.markxailabs.markora.fakes.InMemorySecretStore
import com.markxailabs.markora.fakes.TestClock
import com.markxailabs.markora.net.HttpClients
import com.markxailabs.markora.privacy.SENTINEL_NAME
import io.ktor.http.HttpHeaders
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The GET-only Drive client end to end on fakes (tracer: connect → drive.file token → find/create the app folder
 * → list → metadata → media), C-14, T-11, T-02-15-2: ids validated before any request, the bearer only ever on
 * www.googleapis.com, and nothing but GETs plus the one folder create.
 */
class DriveClientTest {
    private val INBOX = "${AppConfig.APP_NAME} Inbox"

    private class World {
        val clock = TestClock()
        val s3 = FakeS3()
        val drive = FakeDrive()
        val net = FakeNet(FakePlaud(s3Host = s3.host), s3, drive)
        val http = HttpClients(net.engine)
        val auth = LoopbackDriveAuth(
            FakeAuthBrowser(redirect = "http://127.0.0.1:53682/callback") { drive.approve(it) },
            InMemorySecretStore(),
            http,
            drive.clientId,
            drive.clientSecret,
            clock,
        )
        val client = DriveClient(http, auth)

        fun api() = net.log.filter { it.host == FakeDrive.API_HOST }
    }

    private fun connected(block: suspend World.() -> Unit) = runBlocking {
        val w = World()
        w.auth.connect()
        w.block()
    }

    private fun fixture(name: String): ByteArray = Files.readAllBytes(Path.of(System.getProperty("markora.fixtures"), name))

    @Test
    fun findOrCreateFolder() = connected {
        assertNull(client.findAppFolder(INBOX))
        val made = client.findOrCreateAppFolder(INBOX)
        val posts = api().filter { it.method == "POST" }
        assertEquals(1, posts.size)
        assertEquals(FakeDrive.FILES_PATH, posts.single().path)
        assertTrue(posts.single().body.contains("\"mimeType\":\"${DriveClient.FOLDER_MIME}\""))
        assertEquals(DriveClient.FOLDER_MIME, made.mimeType)

        val again = client.findOrCreateAppFolder(INBOX)
        assertEquals(made.id, again.id)
        assertEquals(1, api().count { it.method == "POST" }, "the second call finds it: no second create")

        // A quote in the name is escaped inside the q literal, never breaking out of it.
        assertNull(client.findAppFolder("it's' or name != '"))
    }

    @Test
    fun listChildrenPaged() = connected {
        drive.pageSize = 2
        repeat(5) { drive.addFile("file$it", "n$it.mp3", listOf("inbox1"), byteArrayOf(it.toByte())) }
        drive.addFile("elsewhere", "x.mp3", listOf("other"), byteArrayOf(9))
        val kids = client.listChildren("inbox1")
        assertEquals((0 until 5).map { "file$it" }, kids.map { it.id })
        val lists = api().filter { it.method == "GET" && it.path == FakeDrive.FILES_PATH }
        assertEquals(3, lists.size, "3 pages via nextPageToken")
        assertEquals(listOf(null, "2", "4"), lists.map { parseQueryString(it.query)["pageToken"] })
        lists.forEach {
            val q = parseQueryString(it.query)
            assertEquals(DriveClient.LIST_FIELDS, q["fields"])
            assertEquals("drive", q["spaces"])
        }
    }

    @Test
    fun idValidated() = connected {
        val before = api().size
        for (bad in listOf("a/b", "../x", "a b", "", "x'y", "id?alt=media", "%2e%2e")) {
            assertFailsWith<IllegalArgumentException> { client.getMeta(bad) }
            assertFailsWith<IllegalArgumentException> { client.listChildren(bad) }
            assertFailsWith<IllegalArgumentException> { client.download(bad, ByteArrayOutputStream()) }
        }
        assertEquals(before, api().size, "no request left before validation")
        val e = assertFailsWith<IllegalArgumentException> { requireDriveId("leak'me") }
        assertTrue(!e.toString().contains("leak"), "the message never quotes the id")
    }

    @Test
    fun metaFields() = connected {
        val bytes = fixture("cbr.mp3")
        val f = drive.addFile("abc_DEF-123", "talk.mp3", listOf("inbox1"), bytes)
        val meta = client.getMeta("abc_DEF-123")
        val req = api().last()
        assertEquals("GET", req.method)
        assertEquals("${FakeDrive.FILES_PATH}/abc_DEF-123", req.path)
        assertEquals("id,name,mimeType,md5Checksum,size,createdTime", parseQueryString(req.query)["fields"])
        assertEquals(f.md5, meta.md5Checksum)
        assertEquals(bytes.size.toLong(), meta.size)
        assertEquals("audio/mpeg", meta.mimeType)
    }

    @Test
    fun downloadStreamsAndMd5() = connected {
        val bytes = Random(7).nextBytes(300_000) + fixture("opus.ogg")
        drive.addFile("big1", "big.ogg", listOf("inbox1"), bytes, "audio/ogg")
        val sink = ByteArrayOutputStream()
        val r = client.download("big1", sink)
        assertContentEquals(bytes, sink.toByteArray())
        assertEquals(bytes.size.toLong(), r.bytes)
        assertEquals(assertNotNull(client.getMeta("big1").md5Checksum), r.md5Hex)
        assertEquals("media", parseQueryString(api().first { it.path.endsWith("/big1") }.query)["alt"])

        drive.addFile("gdoc1", "doc", listOf("inbox1"), null, "application/vnd.google-apps.document")
        val e = assertFailsWith<DriveError> { client.download("gdoc1", ByteArrayOutputStream()) }
        assertEquals(403, e.status)
    }

    @Test
    fun bearerOnlyToGoogle() = connected {
        drive.addFile("f1", "a.mp3", listOf("inbox1"), byteArrayOf(1, 2, 3))
        client.findOrCreateAppFolder(INBOX)
        client.listChildren("inbox1")
        client.getMeta("f1")
        client.download("f1", ByteArrayOutputStream())
        fun hasAuth(r: FakeNet.Request) = r.headers.keys.any { it.equals(HttpHeaders.Authorization, true) }
        assertTrue(net.log.isNotEmpty())
        assertTrue(net.log.filter(::hasAuth).all { it.host == FakeDrive.API_HOST }, "Authorization only on www.googleapis.com")
        assertTrue(api().all(::hasAuth), "every Drive call carries the bearer")
        assertTrue(net.log.filter { it.host == FakeDrive.AUTH_HOST }.none(::hasAuth))
    }

    @Test
    fun onlyAllowedMethods() = connected {
        drive.addFile("f1", "a.mp3", listOf("inbox1"), byteArrayOf(1, 2, 3))
        // Every DriveClient method, so the whole class is covered.
        val folder = client.findOrCreateAppFolder(INBOX)
        client.findAppFolder(INBOX)
        client.listChildren(folder.id)
        client.listChildren("inbox1")
        client.getMeta("f1")
        client.download("f1", ByteArrayOutputStream())
        val methods = api().map { it.method }
        assertEquals(1, methods.count { it == "POST" }, "the single folder create")
        assertTrue(methods.all { it == "GET" || it == "POST" }, "only GET plus the one POST: $methods")
        val post = api().single { it.method == "POST" }
        assertEquals(FakeDrive.FILES_PATH, post.path)
        assertTrue(api().none { it.path.endsWith("/trash") || it.body.contains("trashed") })
    }

    @Test
    fun noNamesInLogs() = connected {
        val lines = CopyOnWriteArrayList<String>()
        val saved = AppLog.sink
        AppLog.sink = { lines += it }
        try {
            val f = drive.addFile("secretId123", SENTINEL_NAME, listOf("inbox1"), byteArrayOf(1))
            val kids = client.listChildren("inbox1")
            client.getMeta(f.id)
            client.download(f.id, ByteArrayOutputStream())
            val all = lines + kids.map { it.toString() }
            assertTrue(lines.isNotEmpty())
            assertTrue(all.none { it.contains(SENTINEL_NAME) || it.contains("secretId123") }, "a Drive name or id was logged")
        } finally {
            AppLog.sink = saved
        }
    }
}
