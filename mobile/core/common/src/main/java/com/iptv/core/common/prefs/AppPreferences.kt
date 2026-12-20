package com.iptv.core.common.prefs

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map

/**
 * Preferencias de la app (SharedPreferences): control parental (PIN),
 * refresco automático y ajustes sencillos de un solo usuario.
 */
@Singleton
class AppPreferences @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // -- Refresco automático -------------------------------------------------

    val autoRefreshEnabled: Flow<Boolean> = booleanFlow(KEY_AUTO_REFRESH, default = true)
    val autoRefreshWifiOnly: Flow<Boolean> = booleanFlow(KEY_WIFI_ONLY, default = true)

    suspend fun setAutoRefresh(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_REFRESH, enabled).apply()
    }

    suspend fun setAutoRefreshWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY, wifiOnly).apply()
    }

    fun isAutoRefreshEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_REFRESH, true)
    fun isAutoRefreshWifiOnly(): Boolean = prefs.getBoolean(KEY_WIFI_ONLY, true)

    // -- Descargas ------------------------------------------------------------

    /** Descargas de vídeo sólo por Wi-Fi (por defecto sí: pesan GBs). */
    val downloadsWifiOnly: Flow<Boolean> = booleanFlow(KEY_DOWNLOADS_WIFI_ONLY, default = true)

    fun setDownloadsWifiOnly(wifiOnly: Boolean) {
        prefs.edit().putBoolean(KEY_DOWNLOADS_WIFI_ONLY, wifiOnly).apply()
    }

    fun isDownloadsWifiOnly(): Boolean = prefs.getBoolean(KEY_DOWNLOADS_WIFI_ONLY, true)

    // -- Informes de fallos (opt-in) -----------------------------------------

    val crashReportingEnabled: Flow<Boolean> = booleanFlow(KEY_CRASH_REPORTING, default = false)

    fun setCrashReporting(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CRASH_REPORTING, enabled).apply()
    }

    // -- Control parental (PIN) ----------------------------------------------

    val hasPin: Flow<Boolean> = stringFlow(KEY_PIN_HASH).map { !it.isNullOrBlank() }

    fun hasPinSet(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    /** Define o cambia el PIN. El PIN nunca se guarda en claro. */
    fun setPin(pin: String) {
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes).toHex()
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash(salt, pin))
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val expected = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return expected == hash(salt, pin)
    }

    fun clearPin() {
        prefs.edit().remove(KEY_PIN_SALT).remove(KEY_PIN_HASH).apply()
    }

    // -- Guía EPG (filtro y orden) --------------------------------------------

    val guideFavoritesOnly: Flow<Boolean> = booleanFlow(KEY_GUIDE_FAVORITES, default = false)
    val guideSort: Flow<String?> = stringFlow(KEY_GUIDE_SORT)

    fun setGuideFavoritesOnly(favoritesOnly: Boolean) {
        prefs.edit().putBoolean(KEY_GUIDE_FAVORITES, favoritesOnly).apply()
    }

    fun setGuideSort(sort: String) {
        prefs.edit().putString(KEY_GUIDE_SORT, sort).apply()
    }

    // -- Permisos de Cast -----------------------------------------------------

    /** True si ya se pidieron una vez los permisos de Cast/notificaciones. */
    fun wasCastPermissionsAsked(): Boolean = prefs.getBoolean(KEY_CAST_PERMS_ASKED, false)

    fun setCastPermissionsAsked() {
        prefs.edit().putBoolean(KEY_CAST_PERMS_ASKED, true).apply()
    }

    // -- Reproducción ---------------------------------------------------------

    /**
     * Perfil de búfer del reproductor: "auto" (defaults de ExoPlayer),
     * "low" (arranque/zapping rápido) u "high" (señal inestable).
     */
    val bufferProfile: Flow<String> = stringFlow(KEY_BUFFER_PROFILE).map { it ?: BUFFER_AUTO }

    fun bufferProfile(): String = prefs.getString(KEY_BUFFER_PROFILE, BUFFER_AUTO) ?: BUFFER_AUTO

    fun setBufferProfile(profile: String) {
        prefs.edit().putString(KEY_BUFFER_PROFILE, profile).apply()
    }

    /** Último canal en directo visto: arranque "donde lo dejaste" en TV. */
    fun lastLiveChannelId(): Long = prefs.getLong(KEY_LAST_LIVE_CHANNEL, -1L)

    fun setLastLiveChannelId(id: Long) {
        prefs.edit().putLong(KEY_LAST_LIVE_CHANNEL, id).apply()
    }

    /** En directo: reintento continuo (sin tope) en lugar de capado a unos intentos. */
    val liveReconnectContinuous: Flow<Boolean> =
        booleanFlow(KEY_LIVE_RECONNECT_CONTINUOUS, default = false)

    fun isLiveReconnectContinuous(): Boolean =
        prefs.getBoolean(KEY_LIVE_RECONNECT_CONTINUOUS, false)

    fun setLiveReconnectContinuous(continuous: Boolean) {
        prefs.edit().putBoolean(KEY_LIVE_RECONNECT_CONTINUOUS, continuous).apply()
    }

    // -- Onboarding -----------------------------------------------------------

    /** True cuando el usuario terminó o saltó el tutorial de primer arranque. */
    val onboardingCompleted: Flow<Boolean> = booleanFlow(KEY_ONBOARDING_DONE, default = false)

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
    }

    /** True cuando ya se mostró la pista única de la pantalla de TV en directo. */
    val liveHintSeen: Flow<Boolean> = booleanFlow(KEY_LIVE_HINT_SEEN, default = false)

    fun setLiveHintSeen() {
        prefs.edit().putBoolean(KEY_LIVE_HINT_SEEN, true).apply()
    }

    // -- Guía EPG --------------------------------------------------------------

    /** Instantánea de la última descarga EPG exitosa; 0 = nunca. */
    fun epgLastSyncAt(): Long = prefs.getLong(KEY_EPG_LAST_SYNC, 0L)

    fun setEpgLastSyncAt(atUtc: Long) {
        prefs.edit().putLong(KEY_EPG_LAST_SYNC, atUtc).apply()
    }

    // -- Backfill de idioma ---------------------------------------------------

    /** Versión del detector de idioma ya aplicada al catálogo. */
    fun languageTagVersion(): Int = prefs.getInt(KEY_LANG_TAG_VERSION, 0)

    fun setLanguageTagVersion(version: Int) {
        prefs.edit().putInt(KEY_LANG_TAG_VERSION, version).apply()
    }

    // -- Vinculación móvil ↔ TV (tvlink) --------------------------------------

    /**
     * Permite controlar este dispositivo desde otro en la LAN. Tri-estado:
     * null = automático (activo en TV, inactivo en móviles); Boolean = el
     * usuario lo fijó explícitamente.
     */
    val tvLinkHostEnabled: Flow<Boolean?> = callbackFlow {
        trySend(tvLinkHostEnabledRaw())
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == KEY_TV_LINK_HOST) trySend(tvLinkHostEnabledRaw())
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun setTvLinkHostEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TV_LINK_HOST, enabled).apply()
    }

    /** Resolución del tri-estado: sin preferencia guardada → [isTv]. */
    fun isTvLinkHostEnabled(isTv: Boolean): Boolean =
        tvLinkHostEnabledRaw() ?: isTv

    private fun tvLinkHostEnabledRaw(): Boolean? =
        if (prefs.contains(KEY_TV_LINK_HOST)) prefs.getBoolean(KEY_TV_LINK_HOST, false) else null

    /** Id estable de ESTE dispositivo (lo usan el host y el cliente). */
    fun tvLinkDeviceId(): String {
        var id = prefs.getString(KEY_TV_LINK_DEVICE_ID, null)
        if (id == null) {
            id = UUID.randomUUID().toString().replace("-", "").take(12)
            prefs.edit().putString(KEY_TV_LINK_DEVICE_ID, id).apply()
        }
        return id
    }

    /** TVs conocidas por el cliente: registros "deviceId|name|token|host|port". */
    fun tvLinkKnownTvs(): Set<String> =
        prefs.getStringSet(KEY_TV_LINK_TVS, emptySet()).orEmpty()

    fun setTvLinkKnownTvs(records: Set<String>) {
        prefs.edit().putStringSet(KEY_TV_LINK_TVS, records).apply()
    }

    /** Clientes vinculados por el host: registros "deviceId|name|token". */
    fun tvLinkPairedClients(): Set<String> =
        prefs.getStringSet(KEY_TV_LINK_CLIENTS, emptySet()).orEmpty()

    fun setTvLinkPairedClients(records: Set<String>) {
        prefs.edit().putStringSet(KEY_TV_LINK_CLIENTS, records).apply()
    }

    // -- Internals ------------------------------------------------------------

    private fun booleanFlow(key: String, default: Boolean): Flow<Boolean> = callbackFlow {
        trySend(prefs.getBoolean(key, default))
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) trySend(prefs.getBoolean(key, default))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun stringFlow(key: String): Flow<String?> = callbackFlow {
        trySend(prefs.getString(key, null))
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) trySend(prefs.getString(key, null))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun hash(saltHex: String, pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((saltHex + ":" + pin).toByteArray(Charsets.UTF_8))
            .toHex()

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        const val PREFS_NAME = "iptv_prefs"
        const val KEY_AUTO_REFRESH = "auto_refresh_enabled"
        const val KEY_WIFI_ONLY = "auto_refresh_wifi_only"
        const val KEY_CRASH_REPORTING = "crash_reporting_enabled"
        const val KEY_LANG_TAG_VERSION = "language_tag_version"
        const val KEY_PIN_SALT = "parental_pin_salt"
        const val KEY_PIN_HASH = "parental_pin_hash"
        const val KEY_GUIDE_FAVORITES = "guide_favorites_only"
        const val KEY_GUIDE_SORT = "guide_sort"
        const val KEY_CAST_PERMS_ASKED = "cast_perms_asked"
        const val KEY_ONBOARDING_DONE = "onboarding_completed"
        const val KEY_LIVE_HINT_SEEN = "live_hint_seen"
        const val KEY_DOWNLOADS_WIFI_ONLY = "downloads_wifi_only"
        const val KEY_EPG_LAST_SYNC = "epg_last_sync_at"
        const val KEY_BUFFER_PROFILE = "buffer_profile"
        const val KEY_LIVE_RECONNECT_CONTINUOUS = "live_reconnect_continuous"
        const val KEY_LAST_LIVE_CHANNEL = "last_live_channel_id"
        const val KEY_TV_LINK_HOST = "tvlink_host_enabled"
        const val KEY_TV_LINK_DEVICE_ID = "tvlink_device_id"
        const val KEY_TV_LINK_TVS = "tvlink_known_tvs"
        const val KEY_TV_LINK_CLIENTS = "tvlink_paired_clients"
        const val BUFFER_AUTO = "auto"
        const val BUFFER_LOW = "low"
        const val BUFFER_HIGH = "high"
        const val SALT_BYTES = 16
    }
}
