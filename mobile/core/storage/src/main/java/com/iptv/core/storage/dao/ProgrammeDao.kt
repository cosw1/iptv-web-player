package com.iptv.core.storage.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.iptv.core.storage.entity.ProgrammeEntity
import kotlinx.coroutines.flow.Flow

/** Canal reducido para componer la guía en memoria. */
data class GuideChannelRow(
    val id: Long,
    val name: String,
    val logoUrl: String?,
    val tvgId: String?,
    val nameNorm: String,
)

/** Próximo programa por canal EPG (channelKey) con su nombre alternativo. */
data class GuideNextRow(
    val channelKey: String,
    val channelNameNorm: String,
    val startUtc: Long,
    val endUtc: Long,
    val title: String,
)

/** A channel plus its current and next programme, used by guide UIs. */
data class GuideRow(
    val channelId: Long,
    val channelName: String,
    val channelLogoUrl: String?,
    val channelTvgId: String?,
    val currentId: Long?,
    val currentTitle: String?,
    val currentDescription: String?,
    val currentStartUtc: Long?,
    val currentEndUtc: Long?,
    val currentIconUrl: String?,
    val nextTitle: String?,
    val nextStartUtc: Long?,
    val nextEndUtc: Long?,
)

/** Orden de la guía: el del proveedor, alfabético o favoritos primero. */
enum class GuideSort { PROVIDER, NAME, FAVORITES }

@Dao
interface ProgrammeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(programmes: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    @Transaction
    suspend fun replace(sourceId: Long, programmes: List<ProgrammeEntity>) {
        deleteBySource(sourceId)
        programmes.chunked(500).forEach { insertAll(it) }
    }

    @Query("DELETE FROM programmes WHERE endUtc < :beforeUtc")
    suspend fun purgeEndedBefore(beforeUtc: Long): Int

    /** true si el origen tiene al menos un programa (EPG) importado. */
    @Query("SELECT EXISTS(SELECT 1 FROM programmes WHERE sourceId = :sourceId LIMIT 1)")
    fun observeHasProgrammes(sourceId: Long): Flow<Boolean>

    /**
     * Marca de agua de la tabla: cambia con cada lote insertado, así una
     * importación EPG despierta los recálculos de guía sin sondeo fijo.
     */
    @Query("SELECT MAX(id) FROM programmes WHERE sourceId = :sourceId")
    fun observeWatermark(sourceId: Long): Flow<Long?>

    /** true si la EPG importada cubre el instante actual (hay programas sin terminar). */
    @Query("SELECT EXISTS(SELECT 1 FROM programmes WHERE sourceId = :sourceId AND endUtc > :atUtc LIMIT 1)")
    suspend fun hasFutureProgrammes(sourceId: Long, atUtc: Long): Boolean

    @Query("SELECT * FROM programmes WHERE sourceId = :sourceId AND channelKey = :channelKey AND startUtc <= :atUtc AND endUtc > :atUtc ORDER BY startUtc DESC LIMIT 1")
    fun observeCurrent(sourceId: Long, channelKey: String, atUtc: Long): Flow<ProgrammeEntity?>

    @Query("SELECT * FROM programmes WHERE sourceId = :sourceId AND channelKey = :channelKey AND startUtc > :atUtc ORDER BY startUtc LIMIT 1")
    fun observeNext(sourceId: Long, channelKey: String, atUtc: Long): Flow<ProgrammeEntity?>

    /**
     * Programa en curso / siguiente de un canal concreto (tarjeta de zap en
     * TV). Casa por channelKey (tvgId) o por el nombre del proveedor — el
     * mismo criterio que [guideSnapshot] — preferiendo la coincidencia por
     * clave cuando hay empate.
     */
    @Query(
        """
        SELECT * FROM programmes
        WHERE sourceId = :sourceId
          AND (LOWER(channelKey) = LOWER(:channelKey) OR channelNameNorm = :channelNameNorm)
          AND startUtc <= :atUtc AND endUtc > :atUtc
        ORDER BY (LOWER(channelKey) = LOWER(:channelKey)) DESC, startUtc DESC LIMIT 1
        """
    )
    fun observeCurrentForChannel(
        sourceId: Long,
        channelKey: String,
        channelNameNorm: String,
        atUtc: Long,
    ): Flow<ProgrammeEntity?>

    @Query(
        """
        SELECT * FROM programmes
        WHERE sourceId = :sourceId
          AND (LOWER(channelKey) = LOWER(:channelKey) OR channelNameNorm = :channelNameNorm)
          AND startUtc > :atUtc
        ORDER BY (LOWER(channelKey) = LOWER(:channelKey)) DESC, startUtc LIMIT 1
        """
    )
    fun observeNextForChannel(
        sourceId: Long,
        channelKey: String,
        channelNameNorm: String,
        atUtc: Long,
    ): Flow<ProgrammeEntity?>

    @Query(
        """
        SELECT c.id AS id, c.name AS name, c.logoUrl AS logoUrl,
               c.tvgId AS tvgId, c.providerNameNorm AS nameNorm
        FROM channels c
        WHERE c.sourceId = :sourceId AND c.kind = 'LIVE' AND c.hidden = 0
          AND (c.categoryId IS NULL OR c.categoryId NOT IN
              (SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1))
          AND (:favoritesOnly = 0 OR c.isFavorite = 1)
        ORDER BY
          CASE WHEN :sort = 'NAME' THEN c.nameNorm END,
          CASE WHEN :sort = 'FAVORITES' THEN c.isFavorite END DESC,
          c.sortOrder, c.name
        """
    )
    suspend fun guideChannels(sourceId: Long, favoritesOnly: Boolean, sort: String): List<GuideChannelRow>

    /**
     * Variante paginada de [guideChannels] para la guía en pantalla: la
     * primera página pinta sin esperar al recorrido completo de canales.
     */
    @Query(
        """
        SELECT c.id AS id, c.name AS name, c.logoUrl AS logoUrl,
               c.tvgId AS tvgId, c.providerNameNorm AS nameNorm
        FROM channels c
        WHERE c.sourceId = :sourceId AND c.kind = 'LIVE' AND c.hidden = 0
          AND (c.categoryId IS NULL OR c.categoryId NOT IN
              (SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1))
          AND (:favoritesOnly = 0 OR c.isFavorite = 1)
        ORDER BY
          CASE WHEN :sort = 'NAME' THEN c.nameNorm END,
          CASE WHEN :sort = 'FAVORITES' THEN c.isFavorite END DESC,
          c.sortOrder, c.name
        """
    )
    fun guideChannelsPaged(
        sourceId: Long,
        favoritesOnly: Boolean,
        sort: String,
    ): PagingSource<Int, GuideChannelRow>

    @Query(
        """
        SELECT * FROM programmes
        WHERE sourceId = :sourceId
          AND startUtc <= :atUtc AND startUtc >= :atUtc - 86400000
          AND endUtc > :atUtc
        """
    )
    suspend fun currentProgrammes(sourceId: Long, atUtc: Long): List<ProgrammeEntity>

    @Query(
        """
        SELECT channelKey, channelNameNorm,
               MIN(startUtc) AS startUtc, endUtc, title
        FROM programmes
        WHERE sourceId = :sourceId AND startUtc > :atUtc AND startUtc <= :atUtc + 86400000
        GROUP BY channelKey
        """
    )
    suspend fun nextProgrammes(sourceId: Long, atUtc: Long): List<GuideNextRow>

    /**
     * Búsqueda de emisiones por título ("cuándo lo echan"), paso 1: el MATCH
     * va en una subconsulta IN que materializa el conjunto una vez — igual
     * que `pagingByFts` de canales. Devuelve sólo emisiones en curso o
     * futuras; el canal se resuelve aparte con [liveChannelsForKeys],
     * porque un JOIN con `tvgId OR providerNameNorm` no usaría índice.
     */
    @Query(
        """
        SELECT * FROM programmes
        WHERE id IN (SELECT rowid FROM programmes_fts WHERE programmes_fts MATCH :match)
          AND sourceId = :sourceId AND endUtc > :nowUtc
        ORDER BY startUtc
        LIMIT :limit
        """
    )
    suspend fun searchProgrammeRows(
        sourceId: Long,
        match: String,
        nowUtc: Long,
        limit: Int,
    ): List<ProgrammeEntity>

    /**
     * Paso 2 de la búsqueda EPG: resuelve en una sola pasada los canales de
     * las claves de los programas (tvgId o nombre del proveedor — así un
     * canal renombrado sigue encontrando su EPG). Mismo predicado de
     * visibilidad que el catálogo: nada oculto ni bloqueado aparece como
     * resultado.
     */
    @Query(
        """
        SELECT * FROM channels c
        WHERE c.sourceId = :sourceId AND c.kind = 'LIVE'
          AND c.externalId NOT LIKE 'episode:%'
          AND c.hidden = 0
          AND (c.categoryId IS NULL OR c.categoryId NOT IN
              (SELECT id FROM categories WHERE isLocked = 1 OR hidden = 1))
          AND (c.tvgId IN (:keys) OR c.providerNameNorm IN (:names))
        """
    )
    suspend fun liveChannelsForKeys(
        sourceId: Long,
        keys: List<String>,
        names: List<String>,
    ): List<com.iptv.core.storage.entity.ChannelEntity>

    /**
     * Guía completa sin subconsultas por canal: tres consultas indexadas y el
     * emparejamiento en memoria. Los programas casan por tvgId (channelKey) o
     * por nombre normalizado (channelNameNorm), como hacía la consulta previa.
     */
    suspend fun guideSnapshot(
        sourceId: Long,
        atUtc: Long,
        favoritesOnly: Boolean = false,
        sort: GuideSort = GuideSort.PROVIDER,
    ): List<GuideRow> {
        val channels = guideChannels(sourceId, favoritesOnly, sort.name)
        if (channels.isEmpty()) return emptyList()
        val current = currentProgrammes(sourceId, atUtc)
        val next = nextProgrammes(sourceId, atUtc)
        if (current.isEmpty() && next.isEmpty()) return emptyList()

        val curByKey = HashMap<String, ProgrammeEntity>(current.size)
        val curByName = HashMap<String, ProgrammeEntity>(current.size)
        for (p in current) {
            curByKey.merge(p.channelKey.lowercase(java.util.Locale.ROOT), p) { a, b ->
                if (b.startUtc >= a.startUtc) b else a
            }
            curByName.merge(p.channelNameNorm, p) { a, b -> if (b.startUtc >= a.startUtc) b else a }
        }
        val nextByKey = HashMap<String, GuideNextRow>(next.size)
        val nextByName = HashMap<String, GuideNextRow>(next.size)
        for (n in next) {
            nextByKey[n.channelKey.lowercase(java.util.Locale.ROOT)] = n
            nextByName[n.channelNameNorm] = n
        }

        return channels.mapNotNull { c ->
            val keyNorm = c.tvgId?.lowercase(java.util.Locale.ROOT)
            val cur = keyNorm?.let(curByKey::get) ?: curByName[c.nameNorm]
            val nxt = keyNorm?.let(nextByKey::get) ?: nextByName[c.nameNorm]
            if (cur == null && nxt == null) {
                null
            } else {
                GuideRow(
                    channelId = c.id,
                    channelName = c.name,
                    channelLogoUrl = c.logoUrl,
                    channelTvgId = c.tvgId,
                    currentId = cur?.id,
                    currentTitle = cur?.title,
                    currentDescription = cur?.description,
                    currentStartUtc = cur?.startUtc,
                    currentEndUtc = cur?.endUtc,
                    currentIconUrl = cur?.iconUrl,
                    nextTitle = nxt?.title,
                    nextStartUtc = nxt?.startUtc,
                    nextEndUtc = nxt?.endUtc,
                )
            }
        }
    }
}
