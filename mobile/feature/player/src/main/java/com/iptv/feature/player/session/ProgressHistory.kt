package com.iptv.feature.player.session

import androidx.media3.common.C
import androidx.media3.common.Player
import com.iptv.core.common.playback.NowPlaying
import com.iptv.core.storage.dao.PlaybackHistoryDao
import com.iptv.core.storage.entity.PlaybackHistoryEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Persistencia del progreso de reproducción de VOD/episodios: guarda la
 * posición cada [HISTORY_SAVE_INTERVAL_MS] y la ofrece como punto de
 * reanudación. Sólo lee el estado publicado (nowPlaying/player); nunca
 * muta la reproducción.
 */
internal class ProgressHistory(
    private val dao: PlaybackHistoryDao,
    private val scope: CoroutineScope,
    private val nowPlaying: StateFlow<NowPlaying?>,
    private val player: StateFlow<Player?>,
) {
    private var historyJob: Job? = null

    /** Bucle de persistencia: sólo corre para VOD/episodios. */
    fun start(isLive: Boolean) {
        stop()
        if (isLive) return
        historyJob = scope.launch {
            while (isActive) {
                delay(HISTORY_SAVE_INTERVAL_MS)
                persist()
            }
        }
    }

    fun stop() {
        historyJob?.cancel()
        historyJob = null
    }

    fun persist() {
        val np = nowPlaying.value ?: return
        if (np.isLive) return
        val p = player.value ?: return
        val duration = p.duration
        val position = p.currentPosition
        if (duration <= 0 || duration == C.TIME_UNSET || position <= 0) return
        scope.launch(Dispatchers.IO) { write(np, position, duration) }
    }

    suspend fun write(np: NowPlaying, position: Long, duration: Long) {
        if (position >= duration * COMPLETE_THRESHOLD) {
            dao.delete(np.channelId)
        } else {
            dao.upsert(
                PlaybackHistoryEntity(
                    channelId = np.channelId,
                    sourceId = np.sourceId,
                    positionMs = position,
                    durationMs = duration,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    suspend fun resumePosition(channelId: Long): Long =
        dao.find(channelId)?.let { entry ->
            val completed = entry.durationMs > 0 &&
                entry.positionMs >= entry.durationMs * COMPLETE_THRESHOLD
            if (completed) 0L else entry.positionMs
        } ?: 0L

    private companion object {
        const val HISTORY_SAVE_INTERVAL_MS = 10_000L
        const val COMPLETE_THRESHOLD = 0.95
    }
}
