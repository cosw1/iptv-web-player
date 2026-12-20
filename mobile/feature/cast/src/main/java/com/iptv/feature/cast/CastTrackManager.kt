package com.iptv.feature.cast

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import java.util.Locale

/**
 * Puente de selección de pistas (texto/audio) hacia el receptor Cast.
 *
 * RemoteCastPlayer lista las pistas del receptor en [Player.getCurrentTracks]
 * pero ignora setTrackSelectionParameters (no-op en media3 1.9.x): la
 * activación real va por [RemoteMediaClient.setActiveMediaTracks]. La
 * selección deseada se guarda de forma semántica (idioma + id de pista del
 * receptor) y se reaplica cada vez que el MediaStatus publica pistas, así
 * sobrevive a la carga inicial, al zapping y a las re-conexiones.
 */
internal class CastTrackManager {

    /** Preferencia por tipo de pista ([C.TRACK_TYPE_TEXT] / [C.TRACK_TYPE_AUDIO]). */
    sealed interface Desired {
        /** Sin preferencia: se respeta lo que el receptor tenga activo. */
        data object Unspecified : Desired

        /** Tipo desactivado: ninguna pista suya en el conjunto activo. */
        data object Disabled : Desired

        /**
         * Pista concreta: [castTrackId] cuando ya se resolvió contra el
         * receptor, siempre con idioma de respaldo — los ids cambian al
         * cambiar de stream (zapping) y el idioma mantiene la intención.
         */
        data class Track(
            val language: String?,
            val name: String?,
            val mimeType: String?,
            val castTrackId: Long?,
        ) : Desired
    }

    /** Vista SDK-agnóstica de un MediaTrack (testeable sin Parcelable). */
    data class CastTrackInfo(
        val id: Long,
        val type: Int,
        val subtype: Int,
        val language: String?,
        val name: String?,
        val contentType: String?,
    )

    internal var desiredText: Desired = Desired.Unspecified
    internal var desiredAudio: Desired = Desired.Unspecified

    private var client: RemoteMediaClient? = null
    private var lastRequestedIds: Set<Long>? = null

    /** Engancha el cliente del que leer MediaStatus y al que pedir tracks. */
    fun attach(remoteMediaClient: RemoteMediaClient) {
        if (client === remoteMediaClient) return
        client = remoteMediaClient
        lastRequestedIds = null
    }

    fun detach() {
        client = null
        lastRequestedIds = null
    }

    /** MediaStatus nuevo: reaplica lo deseado sobre las pistas publicadas. */
    fun onStatusUpdated() = applyDesired()

    /** Aplica lo deseado ahora (p. ej. tras adoptar una sesión en curso). */
    fun applyNow() = applyDesired()

    /**
     * Fotografía la selección del player local antes de detenerlo: los subs
     * activos (o el "Off" explícito) y el audio elegido a mano se llevan al
     * receptor; lo demás queda al criterio del receptor.
     */
    fun captureLocalSelection(player: Player) {
        val params = player.trackSelectionParameters
        desiredText = when {
            params.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) -> Desired.Disabled
            else -> selectedFormat(player, C.TRACK_TYPE_TEXT)
                ?.let { Desired.Track(it.language, it.label, it.sampleMimeType, null) }
                ?: Desired.Unspecified
        }
        desiredAudio = when {
            params.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO) -> Desired.Disabled
            hasUserOverride(params, C.TRACK_TYPE_AUDIO) -> selectedFormat(player, C.TRACK_TYPE_AUDIO)
                ?.let { Desired.Track(it.language, it.label, it.sampleMimeType, null) }
                ?: Desired.Unspecified
            else -> Desired.Unspecified
        }
    }

    /**
     * Selección escrita sobre el player remoto (diálogo de pistas): los
     * overrides y los deshabilitados se resuelven por tipo; un tipo no
     * mencionado conserva su deseo previo — elegir audio no tumba los subs.
     */
    fun updateFromParameters(parameters: TrackSelectionParameters) {
        desiredFromParameters(parameters, C.TRACK_TYPE_TEXT) { idx ->
            mediaTracks().getOrNull(idx)?.id
        }?.let { desiredText = it }
        desiredFromParameters(parameters, C.TRACK_TYPE_AUDIO) { idx ->
            mediaTracks().getOrNull(idx)?.id
        }?.let { desiredAudio = it }
        applyDesired()
    }

    // -- Aplicación ---------------------------------------------------------

    private fun mediaTracks(): List<MediaTrack> =
        client?.mediaStatus?.mediaInfo?.mediaTracks ?: emptyList()

    private fun applyDesired() {
        val c = client ?: return
        val status = c.mediaStatus ?: return
        val infos = status.mediaInfo?.mediaTracks.orEmpty().map { it.toInfo() }
        if (infos.isEmpty()) return
        val current = status.activeTrackIds?.toSet().orEmpty()
        val target = targetIds(desiredText, desiredAudio, infos, current)
        if (target == current || target == lastRequestedIds) return
        lastRequestedIds = target
        Log.d(TAG, "setActiveMediaTracks -> $target")
        c.setActiveMediaTracks(target.toLongArray()).setResultCallback { result ->
            // Si el receptor la rechaza, un próximo onStatusUpdated reintenta.
            if (!result.status.isSuccess) {
                lastRequestedIds = null
                Log.w(TAG, "setActiveMediaTracks failed: ${result.status.statusCode}")
            }
        }
    }

    private fun MediaTrack.toInfo() =
        CastTrackInfo(id, type, subtype, language, name, contentType)

    private fun selectedFormat(player: Player, type: Int): Format? =
        player.currentTracks.groups
            .filter { it.type == type }
            .flatMap { g -> (0 until g.length).filter(g::isTrackSelected).map(g::getTrackFormat) }
            .firstOrNull()

    private fun hasUserOverride(params: TrackSelectionParameters, type: Int): Boolean =
        params.overrides.values.any { it.type == type }

    internal companion object {
        private const val TAG = "CastTracks"

        /**
         * Convierte unos TrackSelectionParameters en el [Desired] del tipo
         * pedido, o null cuando el tipo no se menciona (conservar deseo
         * previo). [trackIdAt] mapea índice en mediaInfo.mediaTracks → id.
         */
        internal fun desiredFromParameters(
            parameters: TrackSelectionParameters,
            type: Int,
            trackIdAt: (Int) -> Long?,
        ): Desired? {
            if (parameters.disabledTrackTypes.contains(type)) return Desired.Disabled
            val trackOverride = parameters.overrides.values.firstOrNull {
                it.type == type && it.mediaTrackGroup.length > 0
            }
            if (trackOverride == null) {
                val preferred = if (type == C.TRACK_TYPE_TEXT) {
                    parameters.preferredTextLanguages
                } else {
                    parameters.preferredAudioLanguages
                }
                return preferred.firstOrNull()
                    ?.let { Desired.Track(it, null, null, null) }
            }
            val format = trackOverride.mediaTrackGroup
                .getFormat(trackOverride.trackIndices.firstOrNull() ?: 0)
            // Los TrackGroup del RemoteCastPlayer llevan por id el índice
            // del MediaTrack en mediaInfo.mediaTracks; se resuelve al id
            // real y se guarda el idioma de respaldo para futuros streams.
            val castTrackId = trackOverride.mediaTrackGroup.id.toIntOrNull()?.let(trackIdAt)
            return Desired.Track(format.language, format.label, format.sampleMimeType, castTrackId)
        }

        /** Conjunto activo objetivo: lo ajeno a texto/audio se conserva. */
        internal fun targetIds(
            textDesired: Desired,
            audioDesired: Desired,
            tracks: List<CastTrackInfo>,
            current: Set<Long>,
        ): Set<Long> {
            val known = tracks.map { it.id }.toSet()
            val managed = tracks
                .filter { it.type == MediaTrack.TYPE_TEXT || it.type == MediaTrack.TYPE_AUDIO }
                .map { it.id }.toSet()
            val kept = (current intersect known) - managed
            return kept +
                resolveType(textDesired, tracks.filter { it.type == MediaTrack.TYPE_TEXT }, current) +
                resolveType(audioDesired, tracks.filter { it.type == MediaTrack.TYPE_AUDIO }, current)
        }

        private fun resolveType(
            desired: Desired,
            typeTracks: List<CastTrackInfo>,
            current: Set<Long>,
        ): Set<Long> {
            val ids = typeTracks.map { it.id }.toSet()
            return when (desired) {
                Desired.Unspecified -> current intersect ids
                Desired.Disabled -> emptySet()
                is Desired.Track -> chooseTrack(typeTracks, desired)
                    ?.let { setOf(it.id) }
                    ?: (current intersect ids)
            }
        }

        /**
         * Mejor candidato para la selección deseada: el id explícito si
         * sigue existiendo; si no, idioma normalizado (ISO-639-3) con
         * desempate por nombre y MIME. Null si nada encaja — el llamador
         * conserva lo que esté activo.
         */
        internal fun chooseTrack(
            tracks: List<CastTrackInfo>,
            desired: Desired.Track,
        ): CastTrackInfo? {
            desired.castTrackId?.let { id -> tracks.firstOrNull { it.id == id } }
                ?.let { return it }
            val lang = normalizeLanguage(desired.language)
            var candidates = tracks
            if (lang != null) {
                candidates = tracks.filter { normalizeLanguage(it.language) == lang }
                if (candidates.isEmpty()) return null
            }
            desired.name?.takeIf { it.isNotBlank() }?.let { name ->
                candidates.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?.let { return it }
            }
            desired.mimeType?.takeIf { it.isNotBlank() }?.let { mime ->
                candidates.firstOrNull { it.contentType.equals(mime, ignoreCase = true) }
                    ?.let { return it }
            }
            return candidates.firstOrNull()
        }

        /** Idioma comparable: BCP-47 / ISO-639-1/-2/-3 → ISO-639-3 minúsculas. */
        internal fun normalizeLanguage(language: String?): String? {
            if (language.isNullOrBlank() || language.equals("und", ignoreCase = true)) return null
            return runCatching {
                val locale = Locale.forLanguageTag(language.trim())
                (locale.isO3Language.takeIf { it.isNotBlank() } ?: locale.language)
                    .lowercase(Locale.ROOT)
                    .takeIf { it.isNotBlank() }
            }.getOrNull() ?: language.trim().lowercase(Locale.ROOT)
        }
    }
}
