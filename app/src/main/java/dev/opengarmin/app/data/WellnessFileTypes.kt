package dev.opengarmin.app.data

/**
 * Wellness and non-activity FIT/ZIP file types the sync path pulls from the
 * watch directory.
 *
 * Immutable history types (`FIT_TYPE_44` BIOMETRIC/METRICS, `FIT_TYPE_49`
 * SLEEP_DATA, `FIT_TYPE_73` SkinTemp, `FIT_TYPE_70` Health Snapshot,
 * `FIT_TYPE_79` Sleep Disruption, `FIT_TYPE_61` ECG ZIP, `FIT_TYPE_59`
 * MuscleMap) are remembered by UID once imported.
 *
 * Rewritten-in-place types (`FIT_TYPE_72` FbtBackup, `FIT_TYPE_74`
 * FbtPtdBackup, `FIT_TYPE_68` HRVStatus, `FIT_TYPE_10` Totals, `FIT_TYPE_29`
 * Records, `FIT_TYPE_20` SUMMARY, `FIT_TYPE_38` Score) keep the same item UID
 * as new days are added, so they are cached by `UID:transactionId`.
 *
 * Monitoring (`FIT_TYPE_32`) is pushed on demand by CutWellnessFilesRequest
 * and is excluded from the directory pull to avoid re-downloading old files on
 * every sync.
 */
object WellnessFileTypes {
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

    val pullable = setOf(
        "FIT_TYPE_10", // Totals
        "FIT_TYPE_20", // SUMMARY
        "FIT_TYPE_29", // Records
        "FIT_TYPE_38", // Score
        "FIT_TYPE_44", // Metrics
        "FIT_TYPE_49", // Sleep
        "FIT_TYPE_59", // MuscleMap
        "FIT_TYPE_61", // ECG (.ZIP)
        "FIT_TYPE_68", // HRVStatus
        "FIT_TYPE_70", // HSA (Health Snapshot)
        "FIT_TYPE_72", // FbtBackup
        "FIT_TYPE_73", // SkinTemp
        "FIT_TYPE_74", // FbtPtdBackup
        "FIT_TYPE_79", // SlpDisr (Sleep Disruption)
    )

    val immutable = pullable

    /** Types whose item UID stays constant while content updates with a new transactionId. */
    private val mutableByTransactionId = setOf(
        "FIT_TYPE_10",
        "FIT_TYPE_20",
        "FIT_TYPE_29",
        "FIT_TYPE_38",
        "FIT_TYPE_68",
        "FIT_TYPE_72",
        "FIT_TYPE_74",
    )

    /**
     * Non-FIT container types (such as ECG `.ZIP` archives) that should be
     * archived and forwarded raw to JULIUS without attempting FIT parsing in
     * OpenGarmin's local Room importer.
     */
    private val rawArchiveOnly = setOf("FIT_TYPE_61")

    /** Every type that carries health data, monitoring included. */
    private val health = immutable + setOf("FIT_TYPE_32")

    fun isHealth(type: String?): Boolean = type in health

    fun isPullable(type: String?): Boolean = type in pullable

    fun isImmutable(type: String?): Boolean = type in immutable

    fun isRawArchiveOnly(type: String?): Boolean = type in rawArchiveOnly

    /** Directory folder name matching Venu 3's GarminDevice.xml layout. */
    fun directoryName(type: String?): String = when (type) {
        "FIT_TYPE_4" -> "Activity"
        "FIT_TYPE_10" -> "Totals"
        "FIT_TYPE_20" -> "SUMMARY"
        "FIT_TYPE_29" -> "Records"
        "FIT_TYPE_32" -> "Monitor"
        "FIT_TYPE_38" -> "Score"
        "FIT_TYPE_44" -> "Metrics"
        "FIT_TYPE_49" -> "Sleep"
        "FIT_TYPE_59" -> "MuscleMap"
        "FIT_TYPE_61" -> "ECG"
        "FIT_TYPE_68" -> "HRVStatus"
        "FIT_TYPE_70" -> "HSA"
        "FIT_TYPE_72" -> "FbtBackup"
        "FIT_TYPE_73" -> "SkinTemp"
        "FIT_TYPE_74" -> "FbtPtdBackup"
        "FIT_TYPE_79" -> "SlpDisr"
        else -> type?.takeIf { it.isNotBlank() } ?: "Other"
    }

    /** File extension matching Venu 3's GarminDevice.xml layout. */
    fun fileExtension(type: String?): String = if (type == "FIT_TYPE_61") ".zip" else ".fit"

    /**
     * Cache key for an already-imported wellness item. Rewritten-in-place
     * files keep their UID while incrementing `transactionId`.
     */
    fun cacheKey(type: String?, uid: String, transactionId: Int): String =
        if (type in mutableByTransactionId && transactionId != 0) "$uid:$transactionId" else uid
}
