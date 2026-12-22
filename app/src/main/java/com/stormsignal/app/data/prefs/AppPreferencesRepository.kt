package com.stormsignal.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.stormsignal.app.domain.alerts.OpportunityAlertPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.stormPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "storm_signal_ui_prefs"
)

data class AppPreferences(
    val isDarkTheme: Boolean = true,
    val isProMode: Boolean = false,
    val alertsEnabled: Boolean = true,
    val permissionDeniedOnce: Boolean = false,
    val lastBackgroundCheckMs: Long = 0L,
    val alertHistory: OpportunityAlertPolicy.AlertHistoryState = OpportunityAlertPolicy.AlertHistoryState(),
    val cachedLifecycles: Map<String, String> = emptyMap(),
    val termsAccepted: Boolean = false
)

class AppPreferencesRepository(private val context: Context) {

    companion object {
        private val KEY_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        private val KEY_PRO_MODE = booleanPreferencesKey("is_pro_mode")
        private val KEY_ALERTS_ENABLED = booleanPreferencesKey("alerts_enabled")
        private val KEY_PERMISSION_DENIED = booleanPreferencesKey("alert_permission_denied_once")
        private val KEY_LAST_BG_CHECK_MS = longPreferencesKey("last_bg_alert_check_ms")
        private val KEY_ALERT_HISTORY_JSON = stringPreferencesKey("alert_history_json")
        private val KEY_CACHED_LIFECYCLES_JSON = stringPreferencesKey("cached_radar_lifecycles_json")
        private val KEY_TERMS_ACCEPTED = booleanPreferencesKey("terms_accepted_v1")
        const val LIFECYCLE_CACHE_TTL_MS = 30L * 60L * 1000L

        internal fun encodeLifecycleEntry(stage: String, timestampMs: Long): String = "${stage.trim().uppercase()}|$timestampMs"

        internal fun decodeValidLifecycleEntry(raw: String?, nowMs: Long, ttlMs: Long = LIFECYCLE_CACHE_TTL_MS): String? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|")
            if (parts.size != 2) return null // Reject legacy entries without timestamp!
            val stage = parts[0].trim().uppercase()
            val ts = parts[1].toLongOrNull() ?: return null
            if (ts <= 0L || ts > nowMs + 60_000L || (nowMs - ts) > ttlMs) return null
            return stage
        }

        internal fun encodeStringMap(map: Map<String, String>): String {
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            return obj.toString()
        }

        internal fun decodeStringMap(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                val out = LinkedHashMap<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = obj.optString(k, "")
                }
                out
            }.getOrDefault(emptyMap())
        }

        internal fun encodeHistory(state: OpportunityAlertPolicy.AlertHistoryState): String {
            val mapObj = JSONObject()
            state.lastSentMsByKey.forEach { (k, v) -> mapObj.put(k, v) }
            return JSONObject()
                .put("dayKeyUtc", state.dayKeyUtc)
                .put("sentTodayCount", state.sentTodayCount)
                .put("lastSentMsByKey", mapObj)
                .toString()
        }

        internal fun decodeHistory(raw: String?): OpportunityAlertPolicy.AlertHistoryState {
            if (raw.isNullOrBlank()) return OpportunityAlertPolicy.AlertHistoryState()
            return runCatching {
                val root = JSONObject(raw)
                val mapObj = root.optJSONObject("lastSentMsByKey")
                val map = LinkedHashMap<String, Long>()
                if (mapObj != null) {
                    val keys = mapObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        map[k] = mapObj.optLong(k, 0L)
                    }
                }
                OpportunityAlertPolicy.AlertHistoryState(
                    lastSentMsByKey = map,
                    sentTodayCount = root.optInt("sentTodayCount", 0),
                    dayKeyUtc = root.optString("dayKeyUtc", "")
                )
            }.getOrDefault(OpportunityAlertPolicy.AlertHistoryState())
        }
    }

    val preferencesFlow: Flow<AppPreferences> = context.stormPreferencesDataStore.data.map { prefs ->
        AppPreferences(
            isDarkTheme = prefs[KEY_DARK_THEME] ?: true,
            isProMode = prefs[KEY_PRO_MODE] ?: false,
            alertsEnabled = prefs[KEY_ALERTS_ENABLED] ?: true,
            permissionDeniedOnce = prefs[KEY_PERMISSION_DENIED] ?: false,
            lastBackgroundCheckMs = prefs[KEY_LAST_BG_CHECK_MS] ?: 0L,
            alertHistory = decodeHistory(prefs[KEY_ALERT_HISTORY_JSON]),
            cachedLifecycles = decodeStringMap(prefs[KEY_CACHED_LIFECYCLES_JSON]),
            termsAccepted = prefs[KEY_TERMS_ACCEPTED] ?: false
        )
    }

    suspend fun getSnapshot(): AppPreferences = preferencesFlow.first()

    suspend fun setDarkTheme(enabled: Boolean) {
        context.stormPreferencesDataStore.edit { it[KEY_DARK_THEME] = enabled }
    }

    suspend fun setProMode(enabled: Boolean) {
        context.stormPreferencesDataStore.edit { it[KEY_PRO_MODE] = enabled }
    }

    suspend fun setAlertsEnabled(enabled: Boolean) {
        context.stormPreferencesDataStore.edit { it[KEY_ALERTS_ENABLED] = enabled }
    }

    suspend fun setPermissionDeniedOnce(denied: Boolean) {
        context.stormPreferencesDataStore.edit { it[KEY_PERMISSION_DENIED] = denied }
    }

    suspend fun setTermsAccepted(accepted: Boolean) {
        context.stormPreferencesDataStore.edit { it[KEY_TERMS_ACCEPTED] = accepted }
    }

    suspend fun saveCachedLifecycles(lifecyclesBySymbol: Map<String, String>, savedAtMs: Long = System.currentTimeMillis()) {
        val timestamped = lifecyclesBySymbol.mapValues { (_, raw) ->
            if (raw.contains("|")) raw else encodeLifecycleEntry(raw, savedAtMs)
        }
        context.stormPreferencesDataStore.edit {
            it[KEY_CACHED_LIFECYCLES_JSON] = encodeStringMap(timestamped)
        }
    }

    suspend fun recordBackgroundCheck(
        nowMs: Long,
        updatedHistory: OpportunityAlertPolicy.AlertHistoryState
    ) {
        context.stormPreferencesDataStore.edit {
            it[KEY_LAST_BG_CHECK_MS] = nowMs
            it[KEY_ALERT_HISTORY_JSON] = encodeHistory(updatedHistory)
        }
    }
}
