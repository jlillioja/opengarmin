package dev.opengarmin.app.julius

import android.content.Context
import dev.opengarmin.app.data.WellnessFileTypes
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class PendingJuliusFile(
    val sha256: String,
    val relPath: String,
    val fitType: String,
    val itemUid: String,
    val payloadFile: File,
    val metaFile: File,
)

/**
 * Content-addressed local outbox for raw watch files waiting to be pushed to
 * the user's local JULIUS receiver (`venu3 serve`).
 *
 * Files are deduplicated by SHA-256 both locally (via `uploaded_hashes.txt`)
 * and remotely (via `POST /api/v1/check`), so BLE syncs never lose raw files
 * when away from home Wi-Fi and never upload the same payload twice.
 */
class JuliusSyncOutbox(private val rootDir: File) {
    private val pendingDir = File(rootDir, "pending")
    private val uploadedIndex = File(rootDir, "uploaded_hashes.txt")

    init {
        pendingDir.mkdirs()
    }

    @Synchronized
    fun isAlreadyUploaded(sha256: String): Boolean = sha256 in loadUploadedHashes()

    @Synchronized
    fun enqueueBytes(
        bytes: ByteArray,
        fitType: String,
        relPath: String? = null,
        itemUid: String = "",
    ): Boolean {
        if (bytes.isEmpty()) return false
        val sha = sha256Hex(bytes)
        if (sha in loadUploadedHashes()) return false

        val payloadFile = File(pendingDir, "$sha.bin")
        val metaFile = File(pendingDir, "$sha.json")
        if (payloadFile.isFile && metaFile.isFile) return false

        val normalizedRel = relPath?.takeIf { it.isNotBlank() } ?: buildRelPath(fitType, itemUid, sha)
        val tmpPayload = File(pendingDir, "$sha.bin.tmp")
        tmpPayload.writeBytes(bytes)
        tmpPayload.renameTo(payloadFile)

        val meta = JSONObject()
            .put("sha256", sha)
            .put("rel_path", normalizedRel)
            .put("fit_type", fitType)
            .put("item_uid", itemUid)
            .put("size", bytes.size)
            .put("queued_at", System.currentTimeMillis())
        val tmpMeta = File(pendingDir, "$sha.json.tmp")
        tmpMeta.writeText(meta.toString())
        tmpMeta.renameTo(metaFile)
        return true
    }

    fun enqueueFile(
        file: File,
        fitType: String,
        itemUid: String = "",
        relPath: String? = null,
    ): Boolean {
        if (!file.isFile || file.length() == 0L) return false
        return runCatching {
            enqueueBytes(file.readBytes(), fitType = fitType, relPath = relPath, itemUid = itemUid)
        }.getOrDefault(false)
    }

    /**
     * Scans OpenGarmin's app `filesDir` for previously downloaded `.fit` / `.dec`
     * files and queues any valid FIT payloads not yet uploaded to JULIUS.
     */
    fun backfillFromFilesDir(filesDir: File): Int {
        var added = 0
        val candidates = filesDir.listFiles()?.filter { f ->
            f.isFile && f.length() >= 14 && (
                f.name.endsWith(".fit", ignoreCase = true) ||
                    f.name.endsWith(".dec", ignoreCase = true)
                )
        }.orEmpty()
        for (file in candidates) {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: continue
            if (!looksLikeFit(bytes)) continue
            val rel = "Backfill/${file.nameWithoutExtension}.fit"
            if (enqueueBytes(bytes, fitType = "FIT_BACKFILL", relPath = rel)) {
                added++
            }
        }
        return added
    }

    @Synchronized
    fun pendingItems(): List<PendingJuliusFile> {
        val metas = pendingDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        val out = ArrayList<PendingJuliusFile>(metas.size)
        for (metaFile in metas) {
            val sha = metaFile.name.removeSuffix(".json")
            val payloadFile = File(pendingDir, "$sha.bin")
            if (!payloadFile.isFile) {
                metaFile.delete()
                continue
            }
            val json = runCatching { JSONObject(metaFile.readText()) }.getOrNull() ?: continue
            out += PendingJuliusFile(
                sha256 = sha,
                relPath = json.optString("rel_path").ifBlank { "Other/$sha.fit" },
                fitType = json.optString("fit_type").ifBlank { "UNKNOWN" },
                itemUid = json.optString("item_uid"),
                payloadFile = payloadFile,
                metaFile = metaFile,
            )
        }
        return out
    }

    fun pendingCount(): Int = pendingItems().size

    @Synchronized
    fun markUploaded(sha256: String) {
        val clean = sha256.lowercase()
        val existing = loadUploadedHashes()
        if (clean !in existing) {
            uploadedIndex.parentFile?.mkdirs()
            uploadedIndex.appendText("$clean\n")
        }
        File(pendingDir, "$clean.bin").delete()
        File(pendingDir, "$clean.json").delete()
    }

    private fun loadUploadedHashes(): Set<String> {
        if (!uploadedIndex.isFile) return emptySet()
        return uploadedIndex.readLines()
            .map { it.trim().lowercase() }
            .filter { it.length == 64 }
            .toHashSet()
    }

    companion object {
        fun forContext(context: Context): JuliusSyncOutbox =
            JuliusSyncOutbox(File(context.applicationContext.filesDir, "julius_outbox"))

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                sb.append("%02x".format(b.toInt() and 0xFF))
            }
            return sb.toString()
        }

        fun buildRelPath(fitType: String, itemUid: String, sha256: String): String {
            val dir = WellnessFileTypes.directoryName(fitType)
            val ext = WellnessFileTypes.fileExtension(fitType)
            val cleanUid = itemUid.replace(Regex("[^A-Za-z0-9_-]"), "").take(24)
            val stem = if (cleanUid.isNotEmpty()) "${cleanUid}_${sha256.take(8)}" else sha256.take(16)
            return "$dir/$stem$ext"
        }

        private fun looksLikeFit(bytes: ByteArray): Boolean =
            bytes.size >= 14 &&
                bytes[8] == '.'.code.toByte() &&
                bytes[9] == 'F'.code.toByte() &&
                bytes[10] == 'I'.code.toByte() &&
                bytes[11] == 'T'.code.toByte()
    }
}
