package id.penjagaanak.child.protection

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Sumber jam monotonik perangkat; dipisah agar bisa diuji di JVM tanpa perangkat. */
interface MonotonicClock {
    fun elapsedRealtimeMs(): Long
    fun wallClockMs(): Long
    fun bootCount(): Int?
    fun zone(): ZoneId
}

@Singleton
class AndroidMonotonicClock @Inject constructor(
    @ApplicationContext private val context: Context,
) : MonotonicClock {
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    override fun wallClockMs(): Long = System.currentTimeMillis()
    override fun bootCount(): Int? = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    }.getOrNull()

    override fun zone(): ZoneId = ZoneId.systemDefault()
}

/** Penyimpanan persisten jangkar waktu, batas bawah monotonik, dan insiden tamper. */
interface TrustedTimeStore {
    fun loadAnchor(): TrustedTimeAnchor?
    fun saveAnchor(anchor: TrustedTimeAnchor)

    fun loadHighWaterMs(): Long
    fun saveHighWaterMs(epochMs: Long)

    fun loadLocalBaseline(): LocalTimeBaseline?
    fun saveLocalBaseline(baseline: LocalTimeBaseline)

    fun loadIncident(): ClockTamperIncident?
    fun saveIncident(incident: ClockTamperIncident)
    fun clearIncident()
}

@Singleton
class PrefsTrustedTimeStore @Inject constructor(
    @ApplicationContext context: Context,
) : TrustedTimeStore {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override fun loadAnchor(): TrustedTimeAnchor? {
        if (!prefs.contains(KEY_ANCHOR_SERVER)) return null
        val server = prefs.getLong(KEY_ANCHOR_SERVER, 0L)
        val elapsed = prefs.getLong(KEY_ANCHOR_ELAPSED, -1L)
        val wall = prefs.getLong(KEY_ANCHOR_WALL, 0L)
        if (server <= 0L || elapsed < 0L) return null
        val boot = if (prefs.contains(KEY_ANCHOR_BOOT)) prefs.getInt(KEY_ANCHOR_BOOT, 0) else null
        return TrustedTimeAnchor(
            serverEpochMs = server,
            elapsedRealtimeMs = elapsed,
            wallClockMs = wall,
            bootCount = boot,
        )
    }

    override fun saveAnchor(anchor: TrustedTimeAnchor) {
        prefs.edit().apply {
            putLong(KEY_ANCHOR_SERVER, anchor.serverEpochMs)
            putLong(KEY_ANCHOR_ELAPSED, anchor.elapsedRealtimeMs)
            putLong(KEY_ANCHOR_WALL, anchor.wallClockMs)
            if (anchor.bootCount != null) {
                putInt(KEY_ANCHOR_BOOT, anchor.bootCount)
            } else {
                remove(KEY_ANCHOR_BOOT)
            }
        }.commit()
    }

    override fun loadHighWaterMs(): Long = prefs.getLong(KEY_HIGH_WATER, 0L)

    override fun saveHighWaterMs(epochMs: Long) {
        val current = prefs.getLong(KEY_HIGH_WATER, 0L)
        if (epochMs > current) {
            prefs.edit().putLong(KEY_HIGH_WATER, epochMs).commit()
        }
    }

    override fun loadLocalBaseline(): LocalTimeBaseline? {
        if (!prefs.contains(KEY_BASE_WALL)) return null
        val wall = prefs.getLong(KEY_BASE_WALL, 0L)
        val elapsed = prefs.getLong(KEY_BASE_ELAPSED, -1L)
        if (wall <= 0L || elapsed < 0L) return null
        val boot = if (prefs.contains(KEY_BASE_BOOT)) prefs.getInt(KEY_BASE_BOOT, 0) else null
        return LocalTimeBaseline(wallClockMs = wall, elapsedRealtimeMs = elapsed, bootCount = boot)
    }

    override fun saveLocalBaseline(baseline: LocalTimeBaseline) {
        prefs.edit().apply {
            putLong(KEY_BASE_WALL, baseline.wallClockMs)
            putLong(KEY_BASE_ELAPSED, baseline.elapsedRealtimeMs)
            if (baseline.bootCount != null) {
                putInt(KEY_BASE_BOOT, baseline.bootCount)
            } else {
                remove(KEY_BASE_BOOT)
            }
        }.commit()
    }

    override fun loadIncident(): ClockTamperIncident? {
        val reasonName = prefs.getString(KEY_INCIDENT_REASON, null) ?: return null
        val reason = runCatching { ClockTamperReason.valueOf(reasonName) }.getOrNull() ?: return null
        return ClockTamperIncident(
            reason = reason,
            driftMs = prefs.getLong(KEY_INCIDENT_DRIFT, 0L),
            detectedAtTrustedMs = prefs.getLong(KEY_INCIDENT_AT, 0L),
            requiresFailSafeLock = prefs.getBoolean(KEY_INCIDENT_LOCK, false),
        )
    }

    override fun saveIncident(incident: ClockTamperIncident) {
        prefs.edit()
            .putString(KEY_INCIDENT_REASON, incident.reason.name)
            .putLong(KEY_INCIDENT_DRIFT, incident.driftMs)
            .putLong(KEY_INCIDENT_AT, incident.detectedAtTrustedMs)
            .putBoolean(KEY_INCIDENT_LOCK, incident.requiresFailSafeLock)
            .commit()
    }

    override fun clearIncident() {
        prefs.edit()
            .remove(KEY_INCIDENT_REASON)
            .remove(KEY_INCIDENT_DRIFT)
            .remove(KEY_INCIDENT_AT)
            .remove(KEY_INCIDENT_LOCK)
            .commit()
    }

    private companion object {
        const val FILE_NAME = "penjaga_trusted_time"
        const val KEY_ANCHOR_SERVER = "anchor_server_ms"
        const val KEY_ANCHOR_ELAPSED = "anchor_elapsed_ms"
        const val KEY_ANCHOR_WALL = "anchor_wall_ms"
        const val KEY_ANCHOR_BOOT = "anchor_boot"
        const val KEY_HIGH_WATER = "high_water_ms"
        const val KEY_BASE_WALL = "base_wall_ms"
        const val KEY_BASE_ELAPSED = "base_elapsed_ms"
        const val KEY_BASE_BOOT = "base_boot"
        const val KEY_INCIDENT_REASON = "incident_reason"
        const val KEY_INCIDENT_DRIFT = "incident_drift_ms"
        const val KEY_INCIDENT_AT = "incident_at_ms"
        const val KEY_INCIDENT_LOCK = "incident_lock"
    }
}
