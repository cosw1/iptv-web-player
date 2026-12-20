package com.iptv.core.storage.dao

import android.database.Cursor
import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.ChannelStagingEntity
import kotlinx.coroutines.flow.Flow

/**
 * Excluye canales ocultados por el usuario y canales de categorías
 * bloqueadas u ocultas.
 */
internal const val UNLOCKED_ONLY =
    "hidden = 0 AND (categoryId IS NULL OR categoryId NOT IN " +
        "(SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1))"

/**
 * Orden efectivo en ámbitos acotados (favoritos, dentro de categoría):
 * el manual del usuario si existe y el del proveedor como respaldo.
 * NO se usa en la vista "Todos": allí ordenar por expresión obliga a un
 * filesort por página sobre todo el catálogo.
 */
private const val CUSTOM_OR_PROVIDER_ORDER = "COALESCE(customOrder, sortOrder), name"

@Dao
interface ChannelDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(channels: List<ChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(channel: ChannelEntity): Long

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND externalId = :externalId LIMIT 1")
    suspend fun findByExternalId(sourceId: Long, externalId: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE id = :id")
    suspend fun findById(id: Long): ChannelEntity?

    @Query("SELECT * FROM channels WHERE externalId = :externalId LIMIT 1")
    suspend fun findByExternalIdAnySource(externalId: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND providerNameNorm = :norm LIMIT 1")
    suspend fun findByProviderNameNorm(sourceId: Long, norm: String): ChannelEntity?

    @Query("SELECT * FROM channels WHERE providerNameNorm = :norm LIMIT 1")
    suspend fun findByProviderNameNormAny(norm: String): ChannelEntity?

    /** true si el canal pertenece a una categoría bloqueada por control parental. */
    @Query("SELECT EXISTS(SELECT 1 FROM channels c INNER JOIN categories cat ON cat.id = c.categoryId WHERE c.id = :channelId AND cat.isLocked = 1)")
    suspend fun isInLockedCategory(channelId: Long): Boolean

    // Las filas "episode:*" son sintéticas (se crean al reproducir un
    // episodio para poder reanudarlo); nunca deben aparecer en el catálogo.
    // Los canales de categorías bloqueadas tampoco aparecen nunca.
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    fun pagingBySource(sourceId: Long, kind: String): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND language = :language AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    fun pagingByLanguage(sourceId: Long, kind: String, language: String): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND categoryId = :categoryId AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER")
    fun pagingByCategory(sourceId: Long, categoryId: Long): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND externalId NOT LIKE 'episode:%' AND nameNorm LIKE '%' || :query || '%' ESCAPE '\\' AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    fun pagingBySearch(sourceId: Long, kind: String, query: String): PagingSource<Int, ChannelEntity>

    /**
     * Búsqueda por FTS4: [match] es una consulta MATCH ya construida
     * (`"tok" * "otro" *`). El MATCH va en una subconsulta IN: materializa el
     * conjunto una vez y recorre `channels` por el índice de orden — un JOIN
     * directo haría una sonda FTS por cada fila (~30 s en catálogos grandes).
     */
    @Query(
        "SELECT c.* FROM channels c WHERE c.id IN " +
            "(SELECT rowid FROM channels_fts WHERE channels_fts MATCH :match) " +
            "AND c.sourceId = :sourceId AND c.kind = :kind " +
            "AND c.externalId NOT LIKE 'episode:%' " +
            "AND c.hidden = 0 AND " +
            "(c.categoryId IS NULL OR c.categoryId NOT IN " +
            "(SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1)) " +
            "ORDER BY c.sortOrder, c.name",
    )
    fun pagingByFts(sourceId: Long, kind: String, match: String): PagingSource<Int, ChannelEntity>

    /**
     * Búsqueda con ámbito: cuando el usuario ya navegó a una categoría,
     * favoritos o idioma, el texto filtra sólo ese bucket en vez de todo el
     * origen (null/false = sin ámbito, como las consultas globales).
     */
    @Query(
        "SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind " +
            "AND externalId NOT LIKE 'episode:%' " +
            "AND nameNorm LIKE '%' || :query || '%' ESCAPE '\\' " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR isFavorite = 1) " +
            "AND (:language IS NULL OR language = :language) " +
            "AND $UNLOCKED_ONLY ORDER BY sortOrder, name",
    )
    fun pagingBySearchScoped(
        sourceId: Long,
        kind: String,
        query: String,
        categoryId: Long?,
        favoritesOnly: Boolean,
        language: String?,
    ): PagingSource<Int, ChannelEntity>

    /** Variante FTS4 de [pagingBySearchScoped]; ver [pagingByFts] para el MATCH. */
    @Query(
        "SELECT c.* FROM channels c WHERE c.id IN " +
            "(SELECT rowid FROM channels_fts WHERE channels_fts MATCH :match) " +
            "AND c.sourceId = :sourceId AND c.kind = :kind " +
            "AND c.externalId NOT LIKE 'episode:%' " +
            "AND (:categoryId IS NULL OR c.categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR c.isFavorite = 1) " +
            "AND (:language IS NULL OR c.language = :language) " +
            "AND c.hidden = 0 AND " +
            "(c.categoryId IS NULL OR c.categoryId NOT IN " +
            "(SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1)) " +
            "ORDER BY c.sortOrder, c.name",
    )
    fun pagingByFtsScoped(
        sourceId: Long,
        kind: String,
        match: String,
        categoryId: Long?,
        favoritesOnly: Boolean,
        language: String?,
    ): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND isFavorite = 1 AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER")
    fun pagingFavorites(sourceId: Long, kind: String): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND categoryId IS NULL AND externalId NOT LIKE 'episode:%' AND hidden = 0 ORDER BY sortOrder, name")
    fun pagingUncategorized(sourceId: Long, kind: String): PagingSource<Int, ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND isFavorite = 1 AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER LIMIT :limit")
    fun observeTopFavorites(sourceId: Long, kind: String, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE categoryId = :categoryId AND externalId NOT LIKE 'episode:%' AND hidden = 0 ORDER BY $CUSTOM_OR_PROVIDER_ORDER LIMIT :limit")
    fun observeTopByCategory(categoryId: Long, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND categoryId IS NULL AND externalId NOT LIKE 'episode:%' AND hidden = 0 ORDER BY sortOrder, name LIMIT :limit")
    fun observeUncategorized(sourceId: Long, kind: String, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY sortOrder, name LIMIT :limit")
    fun observeTopByKind(sourceId: Long, kind: String, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND language = :language AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY sortOrder, name LIMIT :limit")
    fun observeTopByLanguage(sourceId: Long, kind: String, language: String, limit: Int): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND categoryId = :categoryId AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER LIMIT :limit")
    fun observeTopInCategory(sourceId: Long, kind: String, categoryId: Long, limit: Int): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /** Proyección (id, name, categoryId) de TODOS los canales: re-etiquetado. */
    @Query("SELECT id, name, categoryId FROM channels")
    suspend fun allIdNameCategory(): List<ChannelIdNameCategory>

    @Query("UPDATE channels SET language = :language WHERE id IN (:ids)")
    suspend fun setLanguageForIds(ids: List<Long>, language: String)

    @Query("SELECT externalId FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun favoriteExternalIds(sourceId: Long): List<String>

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId")
    fun observeCountBySource(sourceId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId")
    suspend fun countBySource(sourceId: Long): Int

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = 'LIVE' AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    suspend fun liveBySource(sourceId: Long): List<ChannelEntity>

    /** Canales en directo de una categoría (filtro del rail de TV). */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = 'LIVE' AND categoryId = :categoryId AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    suspend fun liveByCategory(sourceId: Long, categoryId: Long): List<ChannelEntity>

    /** Canales en directo favoritos (filtro del rail de TV). */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = 'LIVE' AND isFavorite = 1 AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    suspend fun liveFavoritesBySource(sourceId: Long): List<ChannelEntity>

    /**
     * Escaneo ligero de las series de una fuente (sólo las columnas que el
     * detalle usa para agrupar episodios): materializar todas las entidades
     * provocaba picos de memoria al abrir una serie en listas grandes.
     */
    @Query("SELECT id, name, logoUrl, containerExt FROM channels WHERE sourceId = :sourceId AND kind = 'SERIES' AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY")
    fun seriesCursor(sourceId: Long): Cursor

    @Query("SELECT id FROM channels WHERE sourceId = :sourceId AND kind = :kind AND $UNLOCKED_ONLY ORDER BY sortOrder, name")
    suspend fun channelIds(sourceId: Long, kind: String): List<Long>

    /** Primer canal reproducible del tipo dado: arranque directo en TV. */
    @Query("SELECT id FROM channels WHERE sourceId = :sourceId AND kind = :kind AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY sortOrder, name LIMIT 1")
    suspend fun firstChannelId(sourceId: Long, kind: String): Long?

    /** Valida el último canal visto para el arranque de TV: existe, es
     *  en directo, de la fuente activa y no bloqueado/oculto. */
    @Query("SELECT id FROM channels WHERE id = :id AND sourceId = :sourceId AND kind = 'LIVE' AND $UNLOCKED_ONLY")
    suspend fun liveChannelIdOrNull(id: Long, sourceId: Long): Long?


    // -- Descargas ------------------------------------------------------------
    // El carrusel/parrilla "Descargados" une downloads→channels para reutilizar
    // las tarjetas del catálogo; el estado/progreso llega por DownloadDao.

    @Query(
        "SELECT c.* FROM channels c INNER JOIN downloads d ON d.channelId = c.id " +
            "WHERE d.section = :section ORDER BY d.createdAt DESC LIMIT :limit",
    )
    fun observeDownloadedChannels(section: String, limit: Int): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c INNER JOIN downloads d ON d.channelId = c.id " +
            "WHERE d.section = :section ORDER BY d.createdAt DESC",
    )
    fun pagingDownloadedChannels(section: String): PagingSource<Int, ChannelEntity>

    /** Oculta o muestra un canal en toda la app (catálogo, búsqueda y guía). */
    @Query("UPDATE channels SET hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    /**
     * Renombrar sólo toca la copia del usuario (`name`/`nameNorm`); el
     * proveedor sigue en `providerName`/`providerNameNorm`, que es con lo que
     * la EPG sigue emparejando el canal.
     */
    @Query("UPDATE channels SET name = :name, nameNorm = :nameNorm WHERE id = :id")
    suspend fun rename(id: Long, name: String, nameNorm: String)

    /** Devuelve el canal al nombre del proveedor. */
    @Query("UPDATE channels SET name = providerName, nameNorm = providerNameNorm WHERE id = :id")
    suspend fun restoreName(id: Long)

    /** Canales ocultados, para poder recuperarlos desde Ajustes. */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND hidden = 1 ORDER BY kind, name")
    fun observeHidden(sourceId: Long): Flow<List<ChannelEntity>>

    /** Ámbito completo de favoritos para reordenar (mismo filtro que pagingFavorites). */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND kind = :kind AND isFavorite = 1 AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER")
    fun observeFavoritesForReorder(sourceId: Long, kind: String): Flow<List<ChannelEntity>>

    /** Ámbito completo de una categoría para reordenar (mismo filtro que pagingByCategory). */
    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND categoryId = :categoryId AND externalId NOT LIKE 'episode:%' AND $UNLOCKED_ONLY ORDER BY $CUSTOM_OR_PROVIDER_ORDER")
    fun observeCategoryForReorder(sourceId: Long, categoryId: Long): Flow<List<ChannelEntity>>

    @Update
    suspend fun updateAll(channels: List<ChannelEntity>)

    // -- Staging de importación ----------------------------------------------
    // El catálogo nuevo se vuelca en `channels_staging` durante el parseo y se
    // funde en `channels` en una transacción: REPLACE conserva id e isFavorite
    // (playback_history y favoritos sobreviven a la resincronización), la
    // cláusula IS NOT evita reescribir filas idénticas y el NOT IN anti-join
    // borra lo que el proveedor retiró. Las filas "episode:*" se conservan:
    // son la clave del historial de episodios.

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStaging(rows: List<ChannelStagingEntity>)

    @Query("DELETE FROM channels_staging WHERE sourceId = :sourceId")
    suspend fun clearStaging(sourceId: Long)

    /** Rollback por sección cuando un volcado por lotes falla a mitad. */
    @Query("DELETE FROM channels_staging WHERE sourceId = :sourceId AND kind = :kind")
    suspend fun clearStagingByKind(sourceId: Long, kind: String)

    @Query(
        """
        INSERT OR REPLACE INTO channels
            (id, sourceId, categoryId, externalId, name, nameNorm, streamUrl, logoUrl,
             tvgId, groupTitle, kind, containerExt, sortOrder, isFavorite, language,
             userAgent, referrer, providerName, providerNameNorm, customOrder, hidden)
        SELECT x.id, s.sourceId, cat.id, s.externalId,
               CASE WHEN x.name = x.providerName THEN s.name ELSE x.name END,
               CASE WHEN x.name = x.providerName THEN s.nameNorm ELSE x.nameNorm END,
               s.streamUrl,
               s.logoUrl, s.tvgId, s.groupTitle, s.kind, s.containerExt, s.sortOrder,
               x.isFavorite, s.language, s.userAgent, s.referrer,
               s.name, s.nameNorm, x.customOrder, x.hidden
        FROM channels_staging s
        JOIN channels x ON x.sourceId = s.sourceId AND x.externalId = s.externalId
        LEFT JOIN categories cat ON cat.sourceId = s.sourceId AND cat.externalId = s.groupTitle
        WHERE s.sourceId = :sourceId AND (
            x.categoryId IS NOT cat.id OR x.providerName IS NOT s.name
            OR x.providerNameNorm IS NOT s.nameNorm
            OR x.streamUrl IS NOT s.streamUrl OR x.logoUrl IS NOT s.logoUrl OR x.tvgId IS NOT s.tvgId
            OR x.groupTitle IS NOT s.groupTitle OR x.kind IS NOT s.kind
            OR x.containerExt IS NOT s.containerExt OR x.sortOrder IS NOT s.sortOrder
            OR x.language IS NOT s.language OR x.userAgent IS NOT s.userAgent
            OR x.referrer IS NOT s.referrer)
        """,
    )
    suspend fun mergeStagedUpdates(sourceId: Long)

    @Query(
        """
        INSERT INTO channels
            (sourceId, categoryId, externalId, name, nameNorm, streamUrl, logoUrl,
             tvgId, groupTitle, kind, containerExt, sortOrder, isFavorite, language,
             userAgent, referrer, providerName, providerNameNorm)
        SELECT s.sourceId, cat.id, s.externalId, s.name, s.nameNorm, s.streamUrl,
               s.logoUrl, s.tvgId, s.groupTitle, s.kind, s.containerExt, s.sortOrder,
               0, s.language, s.userAgent, s.referrer, s.name, s.nameNorm
        FROM channels_staging s
        LEFT JOIN categories cat ON cat.sourceId = s.sourceId AND cat.externalId = s.groupTitle
        WHERE s.sourceId = :sourceId AND NOT EXISTS (
            SELECT 1 FROM channels x
            WHERE x.sourceId = s.sourceId AND x.externalId = s.externalId)
        """,
    )
    suspend fun insertStagedNew(sourceId: Long)

    // Los items con descarga también sobreviven a la resincronización aunque
    // el proveedor los retire: borrar su fila ancla dejaría el fichero huérfano.

    @Query(
        "DELETE FROM channels WHERE sourceId = :sourceId AND externalId NOT LIKE 'episode:%' " +
            "AND externalId NOT IN (SELECT externalId FROM channels_staging WHERE sourceId = :sourceId) " +
            "AND id NOT IN (SELECT channelId FROM downloads)",
    )
    suspend fun deleteAbsent(sourceId: Long)

    @Query(
        "DELETE FROM channels WHERE sourceId = :sourceId AND kind NOT IN (:keptKinds) " +
            "AND externalId NOT LIKE 'episode:%' " +
            "AND externalId NOT IN (SELECT externalId FROM channels_staging WHERE sourceId = :sourceId) " +
            "AND id NOT IN (SELECT channelId FROM downloads)",
    )
    suspend fun deleteAbsentExcept(sourceId: Long, keptKinds: Collection<String>)
}

/** Proyección ligera para el backfill de idioma (sin cargar la entidad completa). */
data class ChannelIdName(val id: Long, val name: String)

/** Proyección para el re-etiquetado completo: nombre + categoría heredable. */
data class ChannelIdNameCategory(val id: Long, val name: String, val categoryId: Long?)

