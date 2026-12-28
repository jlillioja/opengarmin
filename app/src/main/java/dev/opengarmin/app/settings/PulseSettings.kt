package dev.opengarmin.app.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.opengarmin.app.BuildConfig
import dev.opengarmin.app.diagnostics.Diagnostics
import dev.opengarmin.app.i18n.AppLanguage
import dev.opengarmin.app.i18n.AppStrings
import dev.opengarmin.app.i18n.applyAppLocale
import java.time.Year

/**
 * Local-only user preferences. Health data lives in Room; this holds the small
 * profile values the mockups need (goal, zone reference) and sync metadata.
 */
class PulseSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var stepGoal by mutableIntStateOf(prefs.getInt(KEY_STEP_GOAL, DEFAULT_STEP_GOAL))
        private set
    var maxHeartRate by mutableStateOf(
        prefs.getInt(KEY_MAX_HR, 0).takeIf { it in 100..250 },
    )
        private set
    var heightCm by mutableStateOf(
        prefs.getInt(KEY_HEIGHT_CM, 0).takeIf { it in 100..250 },
    )
        private set
    var weightKg by mutableStateOf(
        prefs.getFloat(KEY_WEIGHT_KG, 0f).takeIf { it in 30f..300f }?.toDouble(),
    )
        private set
    var biologicalSex by mutableStateOf(
        prefs.getString(KEY_BIOLOGICAL_SEX, null)?.takeIf { it in SEX_VALUES },
    )
        private set
    var birthYear by mutableStateOf(
        prefs.getInt(KEY_BIRTH_YEAR, 0).takeIf { it in 1900..(Year.now().value - 10) },
    )
        private set
    var trainingLimitations by mutableStateOf(
        prefs.getString(KEY_TRAINING_LIMITATIONS, null)?.takeIf { it.isNotBlank() },
    )
        private set
    var importedRestingHeartRate by mutableStateOf(
        prefs.getInt(KEY_IMPORTED_RESTING_HR, 0).takeIf { it in 30..120 },
    )
        private set
    var lastSyncAt by mutableStateOf(prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L })
        private set
    var lastSyncStatus by mutableStateOf(prefs.getString(KEY_LAST_STATUS, "") ?: "")
        private set
    var lastSyncError by mutableStateOf(prefs.getString(KEY_LAST_ERROR, "") ?: "")
        private set
    var watchName by mutableStateOf(prefs.getString(KEY_WATCH_NAME, "") ?: "")
        private set
    var autoActivityAnalysisEnabled by mutableStateOf(
        prefs.getBoolean(KEY_AUTO_ANALYSIS, true),
    )
        private set
    var periodicSyncEnabled by mutableStateOf(
        prefs.getBoolean(KEY_PERIODIC_ENABLED, dev.opengarmin.app.sync.SyncPolicy.DEFAULT_ENABLED),
    )
        private set
    var periodicSyncIntervalMinutes by mutableIntStateOf(
        dev.opengarmin.app.sync.SyncPolicy.normalizeInterval(
            prefs.getInt(KEY_PERIODIC_INTERVAL, dev.opengarmin.app.sync.SyncPolicy.DEFAULT_INTERVAL_MINUTES),
        ),
    )
        private set
    var periodicSyncChargingOnly by mutableStateOf(
        prefs.getBoolean(KEY_PERIODIC_CHARGING_ONLY, dev.opengarmin.app.sync.SyncPolicy.DEFAULT_CHARGING_ONLY),
    )
        private set
    var lastSyncAttemptAt by mutableStateOf(
        prefs.getLong(KEY_LAST_ATTEMPT, 0L).takeIf { it > 0L },
    )
        private set
    var lastSyncDurationMs by mutableStateOf(
        prefs.getLong(KEY_LAST_DURATION, 0L).takeIf { it > 0L },
    )
        private set
    var lastSyncTrigger by mutableStateOf(prefs.getString(KEY_LAST_TRIGGER, "") ?: "")
        private set
    var lastSyncKind by mutableStateOf(prefs.getString(KEY_LAST_KIND, "") ?: "")
        private set
    /** Set after seven taps on the About version row; reveals the diagnostics screen. */
    var diagnosticsUnlocked by mutableStateOf(prefs.getBoolean(KEY_DIAGNOSTICS_UNLOCKED, false))
        private set
    /** UI language. [AppLanguage.SYSTEM] follows the Android locale. */
    var appLanguage by mutableStateOf(
        AppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.tag)),
    )
        private set
    var juliusSyncEnabled by mutableStateOf(
        prefs.getBoolean(KEY_JULIUS_ENABLED, BuildConfig.JULIUS_SYNC_URL.isNotBlank()),
    )
        private set
    var juliusSyncUrl by mutableStateOf(
        prefs.getString(KEY_JULIUS_URL, null) ?: BuildConfig.JULIUS_SYNC_URL,
    )
        private set
    var juliusSyncToken by mutableStateOf(
        prefs.getString(KEY_JULIUS_TOKEN, null) ?: BuildConfig.JULIUS_SYNC_TOKEN,
    )
        private set
    var juliusLastSyncAt by mutableStateOf(
        prefs.getLong(KEY_JULIUS_LAST_SYNC, 0L).takeIf { it > 0L },
    )
        private set
    var juliusLastSyncStatus by mutableStateOf(
        prefs.getString(KEY_JULIUS_LAST_STATUS, "") ?: "",
    )
        private set
    var juliusLastSyncError by mutableStateOf(
        prefs.getString(KEY_JULIUS_LAST_ERROR, "") ?: "",
    )
        private set
    var juliusUploadedTotal by mutableIntStateOf(
        prefs.getInt(KEY_JULIUS_UPLOADED_TOTAL, 0),
    )
        private set
    var juliusPendingCount by mutableIntStateOf(
        prefs.getInt(KEY_JULIUS_PENDING_COUNT, 0),
    )
        private set

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        applyPersistedValue(key)
    }

    init {
        // A WorkManager worker owns its own PulseSettings instance in the same
        // process. Listening to prefs keeps the visible activity in sync with
        // background attempts, results, duration and schedule changes.
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        applyAppLocale(appLanguage)
    }

    private fun applyPersistedValue(key: String?) {
        when (key) {
            KEY_HEIGHT_CM -> heightCm = prefs.getInt(KEY_HEIGHT_CM, 0).takeIf { it in 100..250 }
            KEY_WEIGHT_KG -> weightKg = prefs.getFloat(KEY_WEIGHT_KG, 0f)
                .takeIf { it in 30f..300f }?.toDouble()
            KEY_BIOLOGICAL_SEX -> biologicalSex = prefs.getString(KEY_BIOLOGICAL_SEX, null)
                ?.takeIf { it in SEX_VALUES }
            KEY_BIRTH_YEAR -> birthYear = prefs.getInt(KEY_BIRTH_YEAR, 0)
                .takeIf { it in 1900..(Year.now().value - 10) }
            KEY_TRAINING_LIMITATIONS -> trainingLimitations = prefs.getString(KEY_TRAINING_LIMITATIONS, null)
                ?.takeIf { it.isNotBlank() }
            KEY_IMPORTED_RESTING_HR -> importedRestingHeartRate = prefs.getInt(KEY_IMPORTED_RESTING_HR, 0)
                .takeIf { it in 30..120 }
            KEY_LAST_SYNC -> lastSyncAt = prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L }
            KEY_LAST_STATUS -> lastSyncStatus = prefs.getString(KEY_LAST_STATUS, "") ?: ""
            KEY_LAST_ERROR -> lastSyncError = prefs.getString(KEY_LAST_ERROR, "") ?: ""
            KEY_LAST_ATTEMPT -> lastSyncAttemptAt = prefs.getLong(KEY_LAST_ATTEMPT, 0L).takeIf { it > 0L }
            KEY_LAST_DURATION -> lastSyncDurationMs = prefs.getLong(KEY_LAST_DURATION, 0L).takeIf { it > 0L }
            KEY_LAST_TRIGGER -> lastSyncTrigger = prefs.getString(KEY_LAST_TRIGGER, "") ?: ""
            KEY_LAST_KIND -> lastSyncKind = prefs.getString(KEY_LAST_KIND, "") ?: ""
            KEY_AUTO_ANALYSIS -> autoActivityAnalysisEnabled = prefs.getBoolean(KEY_AUTO_ANALYSIS, true)
            KEY_PERIODIC_ENABLED -> periodicSyncEnabled = prefs.getBoolean(KEY_PERIODIC_ENABLED, false)
            KEY_PERIODIC_INTERVAL -> periodicSyncIntervalMinutes = dev.opengarmin.app.sync.SyncPolicy.normalizeInterval(
                prefs.getInt(KEY_PERIODIC_INTERVAL, dev.opengarmin.app.sync.SyncPolicy.DEFAULT_INTERVAL_MINUTES),
            )
            KEY_PERIODIC_CHARGING_ONLY -> periodicSyncChargingOnly = prefs.getBoolean(KEY_PERIODIC_CHARGING_ONLY, false)
            KEY_DIAGNOSTICS_UNLOCKED -> diagnosticsUnlocked = prefs.getBoolean(KEY_DIAGNOSTICS_UNLOCKED, false)
            KEY_APP_LANGUAGE -> {
                appLanguage = AppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.tag))
                applyAppLocale(appLanguage)
            }
            KEY_JULIUS_ENABLED -> juliusSyncEnabled = prefs.getBoolean(
                KEY_JULIUS_ENABLED,
                BuildConfig.JULIUS_SYNC_URL.isNotBlank(),
            )
            KEY_JULIUS_URL -> juliusSyncUrl = prefs.getString(KEY_JULIUS_URL, null) ?: BuildConfig.JULIUS_SYNC_URL
            KEY_JULIUS_TOKEN -> juliusSyncToken = prefs.getString(KEY_JULIUS_TOKEN, null) ?: BuildConfig.JULIUS_SYNC_TOKEN
            KEY_JULIUS_LAST_SYNC -> juliusLastSyncAt = prefs.getLong(KEY_JULIUS_LAST_SYNC, 0L).takeIf { it > 0L }
            KEY_JULIUS_LAST_STATUS -> juliusLastSyncStatus = prefs.getString(KEY_JULIUS_LAST_STATUS, "") ?: ""
            KEY_JULIUS_LAST_ERROR -> juliusLastSyncError = prefs.getString(KEY_JULIUS_LAST_ERROR, "") ?: ""
            KEY_JULIUS_UPLOADED_TOTAL -> juliusUploadedTotal = prefs.getInt(KEY_JULIUS_UPLOADED_TOTAL, 0)
            KEY_JULIUS_PENDING_COUNT -> juliusPendingCount = prefs.getInt(KEY_JULIUS_PENDING_COUNT, 0)
        }
    }

    fun updateAppLanguage(value: AppLanguage) {
        appLanguage = value
        prefs.edit().putString(KEY_APP_LANGUAGE, value.tag).apply()
        applyAppLocale(value)
    }

    /** Translate a string with this instance's selected language. */
    fun localized(text: String): String = AppStrings.translate(text, appLanguage)

    fun localized(text: String, vararg args: Any?): String =
        AppStrings.format(text, appLanguage, *args)

    fun updateAutoActivityAnalysisEnabled(value: Boolean) {
        autoActivityAnalysisEnabled = value
        prefs.edit().putBoolean(KEY_AUTO_ANALYSIS, value).apply()
    }

    fun updatePeriodicSyncEnabled(value: Boolean) {
        periodicSyncEnabled = value
        prefs.edit().putBoolean(KEY_PERIODIC_ENABLED, value).apply()
    }

    fun updatePeriodicSyncInterval(minutes: Int) {
        val safe = dev.opengarmin.app.sync.SyncPolicy.normalizeInterval(minutes)
        periodicSyncIntervalMinutes = safe
        prefs.edit().putInt(KEY_PERIODIC_INTERVAL, safe).apply()
    }

    fun updatePeriodicSyncChargingOnly(value: Boolean) {
        periodicSyncChargingOnly = value
        prefs.edit().putBoolean(KEY_PERIODIC_CHARGING_ONLY, value).apply()
    }

    fun updateStepGoal(value: Int) {
        val safe = value.coerceIn(1_000, 100_000)
        stepGoal = safe
        prefs.edit().putInt(KEY_STEP_GOAL, safe).apply()
    }

    fun updateMaxHeartRate(value: Int?) {
        if (value == null) {
            maxHeartRate = null
            prefs.edit().remove(KEY_MAX_HR).apply()
        } else {
            val safe = value.coerceIn(100, 250)
            maxHeartRate = safe
            prefs.edit().putInt(KEY_MAX_HR, safe).apply()
        }
    }

    fun updateHeightCm(value: Int?) {
        if (value == null) {
            heightCm = null
            prefs.edit().remove(KEY_HEIGHT_CM).apply()
        } else {
            val safe = value.coerceIn(100, 250)
            heightCm = safe
            prefs.edit().putInt(KEY_HEIGHT_CM, safe).apply()
        }
    }

    fun updateWeightKg(value: Double?) {
        if (value == null) {
            weightKg = null
            prefs.edit().remove(KEY_WEIGHT_KG).apply()
        } else {
            val safe = value.coerceIn(30.0, 300.0)
            weightKg = safe
            prefs.edit().putFloat(KEY_WEIGHT_KG, safe.toFloat()).apply()
        }
    }

    fun updateBiologicalSex(value: String?) {
        val safe = value?.lowercase()?.takeIf { it in SEX_VALUES }
        if (safe == null) {
            biologicalSex = null
            prefs.edit().remove(KEY_BIOLOGICAL_SEX).apply()
        } else {
            biologicalSex = safe
            prefs.edit().putString(KEY_BIOLOGICAL_SEX, safe).apply()
        }
    }

    fun updateBirthYear(value: Int?) {
        val safe = value?.coerceIn(1900, Year.now().value - 10)
        if (safe == null) {
            birthYear = null
            prefs.edit().remove(KEY_BIRTH_YEAR).apply()
        } else {
            birthYear = safe
            prefs.edit().putInt(KEY_BIRTH_YEAR, safe).apply()
        }
    }

    fun updateTrainingLimitations(value: String?) {
        val safe = value?.trim()?.take(500)?.takeIf { it.isNotBlank() }
        if (safe == null) {
            trainingLimitations = null
            prefs.edit().remove(KEY_TRAINING_LIMITATIONS).apply()
        } else {
            trainingLimitations = safe
            prefs.edit().putString(KEY_TRAINING_LIMITATIONS, safe).apply()
        }
    }

    fun updateImportedRestingHeartRate(value: Int?) {
        val safe = value?.takeIf { it in 30..120 }
        if (importedRestingHeartRate == safe) return
        importedRestingHeartRate = safe
        if (safe == null) {
            prefs.edit().remove(KEY_IMPORTED_RESTING_HR).apply()
        } else {
            prefs.edit().putInt(KEY_IMPORTED_RESTING_HR, safe).apply()
        }
    }

    fun updateWatchName(name: String) {
        if (name.isBlank()) return
        watchName = name
        prefs.edit().putString(KEY_WATCH_NAME, name).apply()
    }

    fun unlockDiagnostics() {
        diagnosticsUnlocked = true
        prefs.edit().putBoolean(KEY_DIAGNOSTICS_UNLOCKED, true).apply()
    }

    fun recordSyncSuccess(durationMs: Long? = null, trigger: String = lastSyncTrigger) {
        val now = System.currentTimeMillis()
        lastSyncAt = now
        lastSyncStatus = "synced"
        lastSyncError = ""
        lastSyncDurationMs = durationMs
        lastSyncTrigger = trigger
        lastSyncKind = "success"
        prefs.edit()
            .putLong(KEY_LAST_SYNC, now)
            .putString(KEY_LAST_STATUS, "synced")
            .remove(KEY_LAST_ERROR)
            .putString(KEY_LAST_TRIGGER, trigger)
            .putString(KEY_LAST_KIND, "success")
            .apply {
                if (durationMs != null) putLong(KEY_LAST_DURATION, durationMs)
            }
            .apply()
    }

    fun recordSyncStarted(trigger: String = lastSyncTrigger) {
        val now = System.currentTimeMillis()
        lastSyncStatus = "syncing"
        lastSyncError = ""
        lastSyncAttemptAt = now
        lastSyncTrigger = trigger
        prefs.edit()
            .putString(KEY_LAST_STATUS, "syncing")
            .remove(KEY_LAST_ERROR)
            .putLong(KEY_LAST_ATTEMPT, now)
            .putString(KEY_LAST_TRIGGER, trigger)
            .apply()
    }

    fun recordSyncError(
        message: String,
        durationMs: Long? = null,
        trigger: String = lastSyncTrigger,
        kind: String = "transient",
    ) {
        lastSyncStatus = "failed"
        lastSyncError = message
        lastSyncDurationMs = durationMs
        lastSyncTrigger = trigger
        lastSyncKind = kind
        prefs.edit()
            .putString(KEY_LAST_STATUS, "failed")
            .putString(KEY_LAST_ERROR, message.take(300))
            .putString(KEY_LAST_TRIGGER, trigger)
            .putString(KEY_LAST_KIND, kind)
            .apply {
                if (durationMs != null) putLong(KEY_LAST_DURATION, durationMs)
            }
            .apply()
        Diagnostics.record(
            area = Diagnostics.AREA_SYNC,
            code = "SYNC_${kind.uppercase()}",
            message = message,
            level = if (kind == "cancelled") Diagnostics.LEVEL_WARN else Diagnostics.LEVEL_ERROR,
            context = buildMap {
                put("trigger", trigger)
                put("kind", kind)
                durationMs?.let { put("durationMs", it.toString()) }
            },
        )
    }

    fun updateJuliusSyncEnabled(value: Boolean) {
        juliusSyncEnabled = value
        prefs.edit().putBoolean(KEY_JULIUS_ENABLED, value).apply()
    }

    fun updateJuliusServerConfig(url: String, token: String) {
        val cleanUrl = url.trim().trimEnd('/')
        val cleanToken = token.trim()
        juliusSyncUrl = cleanUrl
        juliusSyncToken = cleanToken
        prefs.edit()
            .putString(KEY_JULIUS_URL, cleanUrl)
            .putString(KEY_JULIUS_TOKEN, cleanToken)
            .apply()
    }

    fun recordJuliusSyncSuccess(
        uploadedDelta: Int,
        deduplicatedDelta: Int,
        pendingRemaining: Int,
    ) {
        val now = System.currentTimeMillis()
        val total = juliusUploadedTotal + uploadedDelta
        val summary = buildString {
            append("Synced")
            if (uploadedDelta > 0) append(" · +$uploadedDelta uploaded")
            if (deduplicatedDelta > 0) append(" · $deduplicatedDelta already on JULIUS")
        }
        juliusLastSyncAt = now
        juliusLastSyncStatus = summary
        juliusLastSyncError = ""
        juliusUploadedTotal = total
        juliusPendingCount = pendingRemaining
        prefs.edit()
            .putLong(KEY_JULIUS_LAST_SYNC, now)
            .putString(KEY_JULIUS_LAST_STATUS, summary)
            .remove(KEY_JULIUS_LAST_ERROR)
            .putInt(KEY_JULIUS_UPLOADED_TOTAL, total)
            .putInt(KEY_JULIUS_PENDING_COUNT, pendingRemaining)
            .apply()
    }

    fun recordJuliusSyncError(error: String, pendingRemaining: Int) {
        juliusLastSyncStatus = "Waiting to retry"
        juliusLastSyncError = error.take(300)
        juliusPendingCount = pendingRemaining
        prefs.edit()
            .putString(KEY_JULIUS_LAST_STATUS, "Waiting to retry")
            .putString(KEY_JULIUS_LAST_ERROR, error.take(300))
            .putInt(KEY_JULIUS_PENDING_COUNT, pendingRemaining)
            .apply()
    }

    companion object {
        internal const val PREFS_NAME = "pulse_settings"
        internal const val KEY_APP_LANGUAGE = "app_language"
        const val DEFAULT_STEP_GOAL = 10_000
        private const val KEY_STEP_GOAL = "step_goal"
        private const val KEY_MAX_HR = "max_heart_rate"
        private const val KEY_HEIGHT_CM = "height_cm"
        private const val KEY_WEIGHT_KG = "weight_kg"
        private const val KEY_BIOLOGICAL_SEX = "biological_sex"
        private const val KEY_BIRTH_YEAR = "birth_year"
        private const val KEY_TRAINING_LIMITATIONS = "training_limitations"
        private const val KEY_IMPORTED_RESTING_HR = "imported_resting_hr"
        private val SEX_VALUES = setOf("female", "male", "intersex")
        private const val KEY_LAST_SYNC = "last_sync_at"
        private const val KEY_LAST_STATUS = "last_sync_status"
        private const val KEY_LAST_ERROR = "last_sync_error"
        private const val KEY_WATCH_NAME = "watch_name"
        private const val KEY_AUTO_ANALYSIS = "auto_activity_analysis"
        private const val KEY_PERIODIC_ENABLED = "periodic_sync_enabled"
        private const val KEY_PERIODIC_INTERVAL = "periodic_sync_interval"
        private const val KEY_PERIODIC_CHARGING_ONLY = "periodic_sync_charging_only"
        private const val KEY_LAST_ATTEMPT = "last_sync_attempt_at"
        private const val KEY_LAST_DURATION = "last_sync_duration_ms"
        private const val KEY_LAST_TRIGGER = "last_sync_trigger"
        private const val KEY_LAST_KIND = "last_sync_kind"
        private const val KEY_DIAGNOSTICS_UNLOCKED = "diagnostics_unlocked"
        private const val KEY_JULIUS_ENABLED = "julius_sync_enabled"
        private const val KEY_JULIUS_URL = "julius_sync_url"
        private const val KEY_JULIUS_TOKEN = "julius_sync_token"
        private const val KEY_JULIUS_LAST_SYNC = "julius_last_sync_at"
        private const val KEY_JULIUS_LAST_STATUS = "julius_last_sync_status"
        private const val KEY_JULIUS_LAST_ERROR = "julius_last_sync_error"
        private const val KEY_JULIUS_UPLOADED_TOTAL = "julius_uploaded_total"
        private const val KEY_JULIUS_PENDING_COUNT = "julius_pending_count"
    }
}
