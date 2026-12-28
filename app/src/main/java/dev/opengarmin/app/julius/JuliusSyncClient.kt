package dev.opengarmin.app.julius

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class JuliusUploadSummary(
    val uploaded: Int,
    val deduplicated: Int,
    val failed: Int,
    val lastError: String? = null,
)

data class JuliusTestResult(
    val ok: Boolean,
    val message: String,
)

/**
 * HTTPS client for the JULIUS local sync receiver (`uv run venu3 serve`).
 */
class JuliusSyncClient(
    private val http: OkHttpClient = defaultClient(),
) {
    fun testConnection(baseUrl: String, token: String): JuliusTestResult {
        val base = normalizeBaseUrl(baseUrl)
            ?: return JuliusTestResult(false, "Enter a valid https:// or http:// server URL.")
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            return JuliusTestResult(false, "Enter the bearer token from JULIUS (data/server/token.txt).")
        }

        return try {
            val healthReq = Request.Builder()
                .url("$base/api/v1/health")
                .get()
                .build()
            http.newCall(healthReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return JuliusTestResult(false, "Health check failed (HTTP ${resp.code}).")
                }
            }

            val checkBody = JSONObject()
                .put("hashes", JSONArray())
                .toString()
                .toRequestBody(JSON_MEDIA_TYPE)
            val checkReq = Request.Builder()
                .url("$base/api/v1/check")
                .header("Authorization", "Bearer $cleanToken")
                .post(checkBody)
                .build()
            http.newCall(checkReq).execute().use { resp ->
                when (resp.code) {
                    200 -> JuliusTestResult(true, "Connected to JULIUS and token verified.")
                    401 -> JuliusTestResult(false, "Reachable, but bearer token was rejected (HTTP 401).")
                    else -> JuliusTestResult(false, "Auth check failed (HTTP ${resp.code}).")
                }
            }
        } catch (e: IOException) {
            JuliusTestResult(false, "Could not reach JULIUS: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun flushOutbox(
        outbox: JuliusSyncOutbox,
        baseUrl: String,
        token: String,
    ): JuliusUploadSummary {
        val base = normalizeBaseUrl(baseUrl)
            ?: return JuliusUploadSummary(0, 0, 1, "Invalid JULIUS server URL")
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            return JuliusUploadSummary(0, 0, 1, "Missing JULIUS bearer token")
        }

        val pending = outbox.pendingItems()
        if (pending.isEmpty()) {
            return JuliusUploadSummary(0, 0, 0, null)
        }

        val knownOnServer = checkHashes(base, cleanToken, pending.map { it.sha256 })
            ?: return JuliusUploadSummary(0, 0, pending.size, "Could not reach JULIUS /api/v1/check")

        var deduplicated = 0
        val toUpload = ArrayList<PendingJuliusFile>()
        for (item in pending) {
            if (item.sha256 in knownOnServer) {
                outbox.markUploaded(item.sha256)
                deduplicated++
            } else {
                toUpload += item
            }
        }

        var uploaded = 0
        var failed = 0
        var lastError: String? = null

        for (item in toUpload) {
            val bytes = runCatching { item.payloadFile.readBytes() }.getOrNull()
            if (bytes == null) {
                failed++
                lastError = "Failed to read spooled file ${item.relPath}"
                continue
            }
            val req = Request.Builder()
                .url("$base/api/v1/upload?export=0")
                .header("Authorization", "Bearer $cleanToken")
                .header("X-Venu3-Rel-Path", item.relPath)
                .header("X-Venu3-Fit-Type", item.fitType)
                .header("X-Venu3-Item-Uid", item.itemUid)
                .header("X-Venu3-Sha256", item.sha256)
                .header("X-Venu3-Source", "opengarmin")
                .post(bytes.toRequestBody(OCTET_MEDIA_TYPE))
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        200 -> {
                            outbox.markUploaded(item.sha256)
                            deduplicated++
                        }
                        201 -> {
                            outbox.markUploaded(item.sha256)
                            uploaded++
                        }
                        401 -> {
                            return JuliusUploadSummary(
                                uploaded = uploaded,
                                deduplicated = deduplicated,
                                failed = failed + (toUpload.size - uploaded - deduplicated),
                                lastError = "Bearer token rejected (HTTP 401)",
                            )
                        }
                        403, 422 -> {
                            // Permanent per-file rejection (e.g., non-FIT archived in unparsed/ on server)
                            outbox.markUploaded(item.sha256)
                            deduplicated++
                        }
                        else -> {
                            failed++
                            lastError = "HTTP ${resp.code} uploading ${item.relPath}"
                        }
                    }
                }
            } catch (e: IOException) {
                failed++
                lastError = e.message ?: e.javaClass.simpleName
                break
            }
        }

        if (uploaded > 0) {
            triggerExport(base, cleanToken)
        }

        return JuliusUploadSummary(
            uploaded = uploaded,
            deduplicated = deduplicated,
            failed = failed,
            lastError = lastError,
        )
    }

    private fun checkHashes(baseUrl: String, token: String, hashes: List<String>): Set<String>? {
        val body = JSONObject()
            .put("hashes", JSONArray(hashes))
            .toString()
            .toRequestBody(JSON_MEDIA_TYPE)
        val req = Request.Builder()
            .url("$baseUrl/api/v1/check")
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()
        return try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val arr = JSONObject(raw).optJSONArray("known") ?: return emptySet()
                buildSet {
                    for (i in 0 until arr.length()) {
                        add(arr.optString(i).lowercase())
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun triggerExport(baseUrl: String, token: String) {
        val req = Request.Builder()
            .url("$baseUrl/api/v1/export")
            .header("Authorization", "Bearer $token")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        runCatching {
            http.newCall(req).execute().close()
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaType()

        fun normalizeBaseUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return null
            if (trimmed.length <= 8) return null
            return trimmed
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
