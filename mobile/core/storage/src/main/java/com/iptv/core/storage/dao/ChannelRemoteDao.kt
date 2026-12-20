package com.iptv.core.storage.dao

import androidx.room.Dao
import androidx.room.Query
import com.iptv.core.storage.entity.ChannelEntity

/**
 * Superficie del catálogo remoto (tv-link): páginas suspend, una respuesta
 * por petición — las variantes PagingSource de [ChannelDao] están pensadas
 * para LazyColumn.
 */
@Dao
interface ChannelRemoteDao {

    /** Página filtrada para el catálogo que sirve el enlace móvil ↔ TV.
     *  `group`/`uncat`: tres estados — todo el tipo, un grupo concreto o
     *  sólo canales sin categoría. */
    @Query(
        "SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind " +
            "AND externalId NOT LIKE 'episode:%' " +
            "AND ((:group IS NULL AND :uncat = 0) OR groupTitle = :group " +
            "OR (:uncat = 1 AND (groupTitle IS NULL OR groupTitle = ''))) " +
            "AND (:favoritesOnly = 0 OR isFavorite = 1) " +
            "AND (:language IS NULL OR language = :language) " +
            "AND (:query IS NULL OR nameNorm LIKE '%' || :query || '%' ESCAPE '\\') " +
            "AND $UNLOCKED_ONLY ORDER BY sortOrder, name LIMIT :limit OFFSET :offset",
    )
    suspend fun listForRemote(
        sourceId: Long,
        kind: String,
        group: String?,
        uncat: Boolean,
        language: String?,
        favoritesOnly: Boolean,
        query: String?,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity>

    /** Total del filtro de [listForRemote]: el mando sabe cuándo parar. */
    @Query(
        "SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId AND kind = :kind " +
            "AND externalId NOT LIKE 'episode:%' " +
            "AND ((:group IS NULL AND :uncat = 0) OR groupTitle = :group " +
            "OR (:uncat = 1 AND (groupTitle IS NULL OR groupTitle = ''))) " +
            "AND (:favoritesOnly = 0 OR isFavorite = 1) " +
            "AND (:language IS NULL OR language = :language) " +
            "AND (:query IS NULL OR nameNorm LIKE '%' || :query || '%' ESCAPE '\\') " +
            "AND $UNLOCKED_ONLY",
    )
    suspend fun countForRemote(
        sourceId: Long,
        kind: String,
        group: String?,
        uncat: Boolean,
        language: String?,
        favoritesOnly: Boolean,
        query: String?,
    ): Int

    /** Conteo por grupo (groupTitle) para los chips del catálogo remoto. */
    @Query(
        "SELECT groupTitle AS groupKey, COUNT(*) AS count FROM channels " +
            "WHERE sourceId = :sourceId AND kind = :kind " +
            "AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY " +
            "GROUP BY groupTitle ORDER BY count DESC",
    )
    suspend fun remoteGroupCounts(sourceId: Long, kind: String): List<RemoteGroupCount>
}

/** Proyección del conteo por grupo del catálogo remoto (tv-link). */
data class RemoteGroupCount(val groupKey: String?, val count: Int)
