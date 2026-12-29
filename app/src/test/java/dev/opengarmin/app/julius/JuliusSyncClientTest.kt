package dev.opengarmin.app.julius

import dev.opengarmin.app.data.WellnessFileTypes
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JuliusSyncClientTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `testConnection validates health and bearer token`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"known":[],"missing":[]}"""))

        val client = JuliusSyncClient()
        val result = client.testConnection(server.url("/").toString(), "secret-token")
        assertTrue(result.ok)

        val r1 = server.takeRequest()
        assertEquals("/api/v1/health", r1.path)
        val r2 = server.takeRequest()
        assertEquals("/api/v1/check", r2.path)
        assertEquals("Bearer secret-token", r2.getHeader("Authorization"))
    }

    @Test
    fun `flushOutbox deduplicates known hashes and uploads missing files then exports`() {
        val outbox = JuliusSyncOutbox(tmp.newFolder("outbox"))
        val knownBytes = "already-on-julius".toByteArray()
        val newBytes = "brand-new-fit-bytes".toByteArray()
        val knownSha = JuliusSyncOutbox.sha256Hex(knownBytes)
        val newSha = JuliusSyncOutbox.sha256Hex(newBytes)

        assertTrue(outbox.enqueueBytes(knownBytes, "FIT_TYPE_4", itemUid = "uid1"))
        assertTrue(outbox.enqueueBytes(newBytes, "FIT_TYPE_68", itemUid = "uid2"))
        // Duplicate enqueue of same bytes is ignored
        assertFalse(outbox.enqueueBytes(newBytes, "FIT_TYPE_68", itemUid = "uid2"))
        assertEquals(2, outbox.pendingCount())

        val checkResp = JSONObject()
            .put("known", JSONArray(listOf(knownSha)))
            .put("missing", JSONArray(listOf(newSha)))
            .toString()
        server.enqueue(MockResponse().setResponseCode(200).setBody(checkResp))
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"status":"ingested"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"exported"}"""))

        val client = JuliusSyncClient()
        val summary = client.flushOutbox(outbox, server.url("/").toString(), "my-tok")
        assertEquals(1, summary.uploaded)
        assertEquals(1, summary.deduplicated)
        assertEquals(0, summary.failed)
        assertNull(summary.lastError)
        assertEquals(0, outbox.pendingCount())
        assertTrue(outbox.isAlreadyUploaded(knownSha))
        assertTrue(outbox.isAlreadyUploaded(newSha))

        val checkReq = server.takeRequest()
        assertEquals("/api/v1/check", checkReq.path)
        val uploadReq = server.takeRequest()
        assertEquals("/api/v1/upload?export=0", uploadReq.path)
        assertEquals("Bearer my-tok", uploadReq.getHeader("Authorization"))
        assertEquals("FIT_TYPE_68", uploadReq.getHeader("X-Venu3-Fit-Type"))
        assertEquals(newSha, uploadReq.getHeader("X-Venu3-Sha256"))
        assertTrue(uploadReq.getHeader("X-Venu3-Rel-Path")!!.startsWith("HRVStatus/"))
        val exportReq = server.takeRequest()
        assertEquals("/api/v1/export", exportReq.path)
    }

    @Test
    fun `WellnessFileTypes pulls all data types including future FIT types and skips media`() {
        assertTrue(WellnessFileTypes.isPullable("FIT_TYPE_32", 1024))
        assertTrue(WellnessFileTypes.isPullable("FIT_TYPE_68", 2048))
        assertTrue(WellnessFileTypes.isPullable("FIT_TYPE_999", 512))
        assertTrue(WellnessFileTypes.isPullable("LiveActivity", 256))
        assertFalse(WellnessFileTypes.isPullable("FIT_TYPE_4", 4096))
        assertFalse(WellnessFileTypes.isPullable("MEDIA_TRACK", 1024))
        assertFalse(WellnessFileTypes.isPullable("IQWatchFaces", 1024))
        assertFalse(WellnessFileTypes.isPullable("FIT_TYPE_61", 10L * 1024L * 1024L))

        val monKey = WellnessFileTypes.cacheKey("FIT_TYPE_32", "abc", 12, 999)
        assertEquals("abc:tx12:sz999", monKey)
        assertTrue(WellnessFileTypes.shouldMarkImported("FIT_TYPE_32", monKey))
        assertFalse(WellnessFileTypes.shouldMarkImported("FIT_TYPE_32", "day"))
    }
}
