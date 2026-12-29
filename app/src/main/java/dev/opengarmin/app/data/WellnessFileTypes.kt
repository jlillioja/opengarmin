package dev.opengarmin.app.data

/**
 * Watch file types pulled from the GDI directory and forwarded to JULIUS.
 *
 * Collects every non-activity FIT/JSON/ZIP data type exposed by the watch
 * (including unknown/future `FIT_TYPE_*` types added in firmware updates)
 * while excluding media, Connect IQ `.PRG` apps, and firmware/map blobs.
 *
 * Static/immutable files are remembered by UID; rewritten-in-place files
 * (including directory-backfilled `FIT_TYPE_32` monitoring files) include
 * `transactionId` and `dataSize` in their cache key so updates re-sync
 * automatically without re-downloading unchanged files.
 */
object WellnessFileTypes {
    private const val MAX_PULL_BYTES = 5L * 1024L * 1024L // 5 MiB safety cap

    /** High-value health types explicitly probed if truncated out of the 100-item list. */
    val probeTypes = listOf(
        "FIT_TYPE_49", // Sleep
        "FIT_TYPE_44", // Metrics
        "FIT_TYPE_72", // FbtBackup
        "FIT_TYPE_68", // HRVStatus (Venu 3)
        "FIT_TYPE_73", // SkinTemp (Venu 3)
        "FIT_TYPE_70", // HSA / Health Snapshot (Venu 3)
        "FIT_TYPE_79", // SlpDisr / Sleep Disruption (Venu 3)
        "FIT_TYPE_61", // ECG .ZIP (Venu 3)
    )

    /** Types whose item UID stays constant while content updates in place. */
    private val mutableByVersion = setOf(
        "FIT_TYPE_2",  // Settings
        "FIT_TYPE_3",  // Sports
        "FIT_TYPE_5",  // Workouts
        "FIT_TYPE_7",  // Sched
        "FIT_TYPE_8",  // Location
        "FIT_TYPE_10", // Totals
        "FIT_TYPE_11", // Goals
        "FIT_TYPE_20", // SUMMARY
        "FIT_TYPE_29", // Records
        "FIT_TYPE_32", // Monitor (directory backfill)
        "FIT_TYPE_37", // Clubs
        "FIT_TYPE_38", // Score
        "FIT_TYPE_39", // Adjstmts
        "FIT_TYPE_41", // ChngLog
        "FIT_TYPE_59", // MuscleMap
        "FIT_TYPE_62", // Benchmark
        "FIT_TYPE_68", // HRVStatus
        "FIT_TYPE_71", // ComAct
        "FIT_TYPE_72", // FbtBackup
        "FIT_TYPE_74", // FbtPtdBackup
    )

    /** Non-FIT container types archived raw to JULIUS without local Room FIT parsing. */
    private val rawArchiveOnly = setOf(
        "FIT_TYPE_61",    // ECG .ZIP
        "LiveActivity",   // .json
        "WELLNESS_TYPE_1", // JetLag .json
    )

    /** Core health types that should record diagnostics on unreadable FIT errors. */
    private val health = setOf(
        "FIT_TYPE_29",
        "FIT_TYPE_32",
        "FIT_TYPE_44",
        "FIT_TYPE_49",
        "FIT_TYPE_68",
        "FIT_TYPE_70",
        "FIT_TYPE_72",
        "FIT_TYPE_73",
        "FIT_TYPE_79",
    )

    /** Non-data/binary prefixes that must never be pulled over BLE. */
    private val excludedPrefixes = listOf("MEDIA_", "IQ", "Software", "TimeZone", "Map", "Audio", "Voice")

    fun isHealth(type: String?): Boolean = type in health

    fun isPullable(type: String?, dataSize: Long = 0L): Boolean {
        if (type.isNullOrBlank()) return false
        if (type == "FIT_TYPE_4") return false // handled by the dedicated activity queue
        if (dataSize > MAX_PULL_BYTES) return false
        if (excludedPrefixes.any { type.startsWith(it, ignoreCase = true) }) return false
        return type.startsWith("FIT_TYPE_") ||
            type.startsWith("WELLNESS_TYPE_") ||
            type == "FITBinary" ||
            type == "LiveActivity"
    }

    /**
     * True when the item UID (or versioned cacheKey) should be recorded in
     * Room's `wellness_files` table once imported. `FIT_TYPE_32` stays false
     * for bare UIDs from CutWellnessFilesRequest; directory-backfilled
     * `FIT_TYPE_32` items use a versioned `:sz` key handled explicitly.
     */
    fun isImmutable(type: String?): Boolean =
        type != null && type != "FIT_TYPE_32" && isPullable(type)

    fun shouldMarkImported(type: String?, itemUid: String): Boolean =
        isImmutable(type) || (type == "FIT_TYPE_32" && ":sz" in itemUid)

    fun isRawArchiveOnly(type: String?): Boolean = type in rawArchiveOnly

    /** Directory folder name matching Venu 3's GarminDevice.xml layout. */
    fun directoryName(type: String?): String = when (type) {
        "FIT_TYPE_2" -> "Settings"
        "FIT_TYPE_3" -> "Sports"
        "FIT_TYPE_4" -> "Activity"
        "FIT_TYPE_5" -> "Workouts"
        "FIT_TYPE_7" -> "Sched"
        "FIT_TYPE_8" -> "Location"
        "FIT_TYPE_10" -> "Totals"
        "FIT_TYPE_11" -> "Goals"
        "FIT_TYPE_20" -> "SUMMARY"
        "FIT_TYPE_29" -> "Records"
        "FIT_TYPE_32" -> "Monitor"
        "FIT_TYPE_37" -> "Clubs"
        "FIT_TYPE_38" -> "Score"
        "FIT_TYPE_39" -> "Adjstmts"
        "FIT_TYPE_41" -> "ChngLog"
        "FIT_TYPE_44" -> "Metrics"
        "FIT_TYPE_49" -> "Sleep"
        "FIT_TYPE_59" -> "MuscleMap"
        "FIT_TYPE_61" -> "ECG"
        "FIT_TYPE_62" -> "Benchmark"
        "FIT_TYPE_68" -> "HRVStatus"
        "FIT_TYPE_70" -> "HSA"
        "FIT_TYPE_71" -> "ComAct"
        "FIT_TYPE_72" -> "FbtBackup"
        "FIT_TYPE_73" -> "SkinTemp"
        "FIT_TYPE_74" -> "FbtPtdBackup"
        "FIT_TYPE_79" -> "SlpDisr"
        "LiveActivity" -> "LiveActivity"
        "WELLNESS_TYPE_1" -> "JetLag"
        else -> type?.takeIf { it.isNotBlank() } ?: "Other"
    }

    /** File extension matching Venu 3's GarminDevice.xml layout. */
    fun fileExtension(type: String?): String = when (type) {
        "FIT_TYPE_61" -> ".zip"
        "LiveActivity", "WELLNESS_TYPE_1" -> ".json"
        else -> ".fit"
    }

    /**
     * Cache key for an already-imported watch item.
     * - `FIT_TYPE_32` directory items include both `transactionId` and `dataSize`
     *   so rewritten/growing monitoring files re-sync without re-pulling old ones.
     * - Other rewritten-in-place types include `transactionId` (or `dataSize` if 0).
     * - Immutable history types (`FIT_TYPE_44`, `FIT_TYPE_49`, etc.) use UID alone.
     */
    fun cacheKey(type: String?, uid: String, transactionId: Int, dataSize: Long = 0L): String {
        if (uid.isEmpty()) return ""
        if (type == "FIT_TYPE_32") {
            return "$uid:tx$transactionId:sz$dataSize"
        }
        if (type in mutableByVersion) {
            return if (transactionId != 0) "$uid:$transactionId" else "$uid:sz$dataSize"
        }
        return uid
    }
}
