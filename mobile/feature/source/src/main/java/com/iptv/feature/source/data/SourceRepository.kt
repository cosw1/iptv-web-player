package com.iptv.feature.source.data

import android.net.Uri
import androidx.room.withTransaction
import com.iptv.core.common.dispatchers.AppDispatchers
import com.iptv.core.common.download.DownloadController
import com.iptv.core.common.text.LanguageTag
import com.iptv.core.network.DEFAULT_USER_AGENT
import com.iptv.core.storage.dao.CategoryDao
import com.iptv.core.storage.dao.ChannelDao
import com.iptv.core.storage.dao.PlaybackHistoryDao
import com.iptv.core.storage.dao.ProgrammeDao
import com.iptv.core.storage.dao.SourceDao
import com.iptv.core.storage.db.AppDatabase
import com.iptv.core.storage.entity.CategoryEntity
import com.iptv.core.storage.entity.ChannelEntity
import com.iptv.core.storage.entity.ChannelStagingEntity
import com.iptv.core.storage.entity.Kinds
import android.util.Log
import com.iptv.core.storage.entity.SourceEntity
import com.iptv.core.storage.entity.SourceTypes
import com.iptv.core.storage.security.CredentialCrypto
import com.iptv.feature.source.data.m3u.M3uContentClassifier
import com.iptv.feature.source.data.m3u.M3uParser
import com.iptv.feature.source.data.xtream.HttpCodeException
import com.iptv.feature.source.data.xtream.XtreamClient
import com.iptv.feature.source.domain.SourceError
import com.iptv.feature.source.domain.SourceSyncPhase
import com.iptv.feature.source.domain.SyncStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Slice "source": alta, validación y sincronización de fuentes (M3U por URL y
 * Xtream Codes). Toda la lógica de este caso de uso vive aquí, dentro del slice.
 */
@Singleton
class SourceRepository @Inject constructor(
    private val database: AppDatabase,
    private val sourceDao: SourceDao,
    private val categoryDao: CategoryDao,
    private val channelDao: ChannelDao,
    private val programmeDao: ProgrammeDao,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val httpClient: OkHttpClient,
    private val xtreamClient: XtreamClient,
    private val credentialCrypto: CredentialCrypto,
    private val downloadController: DownloadController,
    private val playlistFiles: PlaylistFileStore,
    private val dispatchers: AppDispatchers,
) {

    // El staging y el merge no son atómicos entre sí: si dos syncs (worker
    // periódico y un refresco manual, por ejemplo) se solapan, una borra el
    // volcado de la otra y su merge eliminaría filas como "ausentes". El
    // candado serializa cualquier importación de catálogo por fuente.
    private val syncMutex = Mutex()

    fun observeSources(): Flow<List<SourceEntity>> = sourceDao.observeAll()

    fun observeActiveSource(): Flow<SourceEntity?> = sourceDao.observeActive()

    fun addM3uUrl(
        displayName: String?,
        rawUrl: String,
        activateOnSuccess: Boolean = true,
    ): Flow<SourceSyncPhase> = flow {
        val url = rawUrl.trim()
        val cleanName = displayName?.trim()?.takeIf { it.isNotBlank() }
        if (url.toHttpUrlOrNull() == null) {
            emit(SourceSyncPhase.Failed(SourceError.InvalidUrl))
            return@flow
        }
        emit(SourceSyncPhase.Progress(SyncStep.CONNECTING, 0))
        var createdSourceId: Long? = null
        try {
            val request = Request.Builder().url(url).header("User-Agent", DEFAULT_USER_AGENT).build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val error = if (response.code == 404 || response.code == 410) SourceError.NotFound else SourceError.Network
                    emit(SourceSyncPhase.Failed(error))
                    return@flow
                }
                val body = response.body
                val existingSource = sourceDao.findByUrl(url)
                val sourceId = existingSource?.id ?: ensureM3uSource(url, cleanName)
                if (existingSource == null) createdSourceId = sourceId
                val charset = body.contentType()?.charset() ?: Charsets.UTF_8
                BufferedReader(InputStreamReader(body.byteStream(), charset)).use { reader ->
                    importPlaylist(sourceId, reader) { count ->
                        emit(SourceSyncPhase.Progress(SyncStep.IMPORTING, count))
                    }
                }
                if (activateOnSuccess) sourceDao.setActive(sourceId)
                createdSourceId = null
                emit(SourceSyncPhase.Done(sourceId))
            }
        } catch (e: EmptyPlaylistException) {
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.EmptyPlaylist))
        } catch (e: IOException) {
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.Network))
        } catch (e: Exception) {
            if (e is CancellationException) {
                withContext(NonCancellable) { cleanupFailedImport(createdSourceId) }
                throw e
            }
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.Unknown))
        }
    }.flowOn(dispatchers.io)

    fun addM3uFile(
        displayName: String?,
        rawUri: String,
        activateOnSuccess: Boolean = true,
    ): Flow<SourceSyncPhase> = flow {
        val uri = Uri.parse(rawUri)
        val cleanName = displayName?.trim()?.takeIf { it.isNotBlank() }
        if (uri.scheme != "content") {
            emit(SourceSyncPhase.Failed(SourceError.FileAccess))
            return@flow
        }
        emit(SourceSyncPhase.Progress(SyncStep.CONNECTING, 0))
        var copiedFile: File? = null
        var sourceId: Long? = null
        try {
            val stored = playlistFiles.copyToInternalStorage(uri)
            val file = stored.file
            if (stored.created) copiedFile = file
            val sourceName = cleanName ?: playlistFiles.displayName(uri)
            val existingSource = sourceDao.findByUrl(file.absolutePath)
            val id = existingSource?.id ?: ensureM3uFile(file, sourceName)
            if (existingSource == null) sourceId = id
            file.bufferedReader(playlistFiles.detectCharset(file)).use { reader ->
                importPlaylist(id, reader) { count ->
                    emit(SourceSyncPhase.Progress(SyncStep.IMPORTING, count))
                }
            }
            if (activateOnSuccess) sourceDao.setActive(id)
            sourceId = null
            copiedFile = null
            emit(SourceSyncPhase.Done(id))
        } catch (e: EmptyPlaylistException) {
            cleanupFailedFileImport(sourceId, copiedFile)
            emit(SourceSyncPhase.Failed(SourceError.EmptyPlaylist))
        } catch (e: IOException) {
            cleanupFailedFileImport(sourceId, copiedFile)
            emit(SourceSyncPhase.Failed(SourceError.FileAccess))
        } catch (e: SecurityException) {
            cleanupFailedFileImport(sourceId, copiedFile)
            emit(SourceSyncPhase.Failed(SourceError.FileAccess))
        } catch (e: Exception) {
            if (e is CancellationException) {
                withContext(NonCancellable) { cleanupFailedFileImport(sourceId, copiedFile) }
                throw e
            }
            cleanupFailedFileImport(sourceId, copiedFile)
            emit(SourceSyncPhase.Failed(SourceError.Unknown))
        }
    }.flowOn(dispatchers.io)

    /** Login Xtream y sincronización de TV, películas y series. */
    fun loginAndSyncXtream(
        displayName: String?,
        rawServer: String,
        username: String,
        password: String,
        activateOnSuccess: Boolean = true,
    ): Flow<SourceSyncPhase> = flow {
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        val cleanName = displayName?.trim()?.takeIf { it.isNotBlank() }
        if (rawServer.isBlank() || cleanUser.isBlank() || cleanPass.isBlank()) {
            emit(SourceSyncPhase.Failed(SourceError.InvalidUrl))
            return@flow
        }
        val server = parseServer(rawServer) ?: run {
            emit(SourceSyncPhase.Failed(SourceError.InvalidUrl))
            return@flow
        }
        emit(SourceSyncPhase.Progress(SyncStep.AUTHENTICATING, 0))
        var createdSourceId: Long? = null
        try {
            val response = xtreamClient.authenticate(server.scheme, server.host, server.port, cleanUser, cleanPass)
            val user = response.user_info
            if (user.auth != 1) {
                emit(SourceSyncPhase.Failed(SourceError.InvalidCredentials))
                return@flow
            }
            if (!user.status.equals("Active", ignoreCase = true)) {
                emit(SourceSyncPhase.Failed(SourceError.AccountInactive(user.status)))
                return@flow
            }
            val existing = sourceDao.findAccount(SourceTypes.XTREAM, server.host, cleanUser)
            val sourceId = ensureXtreamSource(server, cleanUser, cleanPass, cleanName)
            if (existing == null) createdSourceId = sourceId
            syncXtreamCatalog(sourceId, server, cleanUser, cleanPass).collect { phase ->
                when (phase) {
                    is SourceSyncPhase.Done -> {
                        if (activateOnSuccess) sourceDao.setActive(sourceId)
                        createdSourceId = null
                        emit(phase)
                    }
                    is SourceSyncPhase.Failed -> {
                        cleanupFailedImport(createdSourceId)
                        createdSourceId = null
                        emit(phase)
                    }
                    else -> emit(phase)
                }
            }
        } catch (e: HttpCodeException) {
            cleanupFailedImport(createdSourceId)
            val error = if (e.code == 401 || e.code == 403) SourceError.InvalidCredentials else SourceError.Network
            emit(SourceSyncPhase.Failed(error))
        } catch (e: IOException) {
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.Network))
        } catch (e: SerializationException) {
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.InvalidUrl))
        } catch (e: Exception) {
            if (e is CancellationException) {
                withContext(NonCancellable) { cleanupFailedImport(createdSourceId) }
                throw e
            }
            cleanupFailedImport(createdSourceId)
            emit(SourceSyncPhase.Failed(SourceError.Unknown))
        }
    }.flowOn(dispatchers.io)

    /** Resincroniza una fuente existente (M3U por URL o Xtream). */
    fun refresh(source: SourceEntity): Flow<SourceSyncPhase> = flow {
        when (source.type) {
            SourceTypes.M3U_URL -> {
                val url = source.url
                if (url.isNullOrBlank()) {
                    emit(SourceSyncPhase.Failed(SourceError.InvalidUrl))
                } else {
                    emitAll(addM3uUrl(source.name, url, activateOnSuccess = false))
                }
            }

            SourceTypes.M3U_FILE -> {
                val path = source.url
                if (path.isNullOrBlank()) {
                    emit(SourceSyncPhase.Failed(SourceError.FileAccess))
                } else {
                    try {
                        val file = File(path)
                        file.bufferedReader(playlistFiles.detectCharset(file)).use { reader ->
                            importPlaylist(source.id, reader) { count ->
                                emit(SourceSyncPhase.Progress(SyncStep.IMPORTING, count))
                            }
                        }
                        emit(SourceSyncPhase.Done(source.id))
                    } catch (e: EmptyPlaylistException) {
                        emit(SourceSyncPhase.Failed(SourceError.EmptyPlaylist))
                    } catch (e: IOException) {
                        emit(SourceSyncPhase.Failed(SourceError.FileAccess))
                    }
                }
            }

            SourceTypes.XTREAM -> {
                val server = source.url?.toHttpUrlOrNull()
                val password = source.passwordEnc?.let { credentialCrypto.decrypt(it) }
                val username = source.username
                if (server == null || password == null || username.isNullOrBlank()) {
                    emit(SourceSyncPhase.Failed(SourceError.Unknown))
                } else {
                    val parsed = ParsedServer(server.scheme, server.host, server.port)
                    try {
                        emitAll(syncXtreamCatalog(source.id, parsed, username, password))
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        emit(SourceSyncPhase.Failed(SourceError.Unknown))
                    }
                }
            }

            else -> emit(SourceSyncPhase.Failed(SourceError.Unknown))
        }
    }.flowOn(dispatchers.io)

    suspend fun setActiveSource(id: Long) {
        sourceDao.setActive(id)
    }

    suspend fun deleteSource(id: Long) {
        downloadController.removeForSource(id)
        syncMutex.withLock {
            val source = sourceDao.findById(id)
            // Fuera de la transacción ya se limpiaron las descargas.
            database.withTransaction {
                channelDao.deleteBySource(id)
                categoryDao.deleteBySource(id)
                channelDao.clearStaging(id)
                categoryDao.clearStaging(id)
                programmeDao.deleteBySource(id)
                playbackHistoryDao.deleteBySource(id)
                sourceDao.deleteById(id)
            }
            if (source?.type == SourceTypes.M3U_FILE) source.url?.let(::File)?.let(playlistFiles::delete)
            if (sourceDao.observeActive().first() == null) {
                sourceDao.observeAll().first().firstOrNull()?.let { sourceDao.setActive(it.id) }
            }
        }
    }

    private fun syncXtreamCatalog(sourceId: Long, server: ParsedServer, username: String, password: String): Flow<SourceSyncPhase> = flow {
        syncMutex.withLock {
        emit(SourceSyncPhase.Progress(SyncStep.FETCHING, 0))
        // Las colecciones de streams se vuelcan a staging por lotes a medida
        // que el cliente las parsea: materializar las tres completas en
        // memoria provocaba OOM con catálogos grandes. Las seis peticiones
        // siguen en paralelo (tarda lo que tarda la respuesta más lenta).
        channelDao.clearStaging(sourceId)
        val missing = ConcurrentHashMap.newKeySet<String>()
        val (categories, stagedCount) = coroutineScope {
            val liveCategories = async {
                xtreamClient.liveCategories(server.scheme, server.host, server.port, username, password)
            }
            val vodCategories = async {
                optionalCatalog("vod_categories") { xtreamClient.vodCategories(server.scheme, server.host, server.port, username, password) }
            }
            val seriesCategories = async {
                optionalCatalog("series_categories") { xtreamClient.seriesCategories(server.scheme, server.host, server.port, username, password) }
            }
            val categoriesDeferred = async {
                val vodCats = vodCategories.await().also { if (it == null) missing += SECTION_VOD }
                val seriesCats = seriesCategories.await().also { if (it == null) missing += SECTION_SERIES }
                buildList {
                    addAll(liveCategories.await().toEntities(sourceId, Kinds.LIVE))
                    addAll(vodCats.orEmpty().toEntities(sourceId, Kinds.VOD))
                    addAll(seriesCats.orEmpty().toEntities(sourceId, Kinds.SERIES))
                }
            }
            // Cada canal hereda el idioma de su categoría (prefijo "ES -",
            // "AR|"…): el mapa llega como Deferred para no bloquear el parseo
            // mientras se resuelven las categorías (peticiones pequeñas).
            val langByGroup = async { categoriesDeferred.await().associate { it.externalId to it.language } }

            val live = async {
                stageSection(sourceId, Kinds.LIVE, SECTION_LIVE, optional = false, missing,
                    fetch = { xtreamClient.liveStreams(server.scheme, server.host, server.port, username, password, it) },
                ) { it.toLiveEntity(sourceId, server, username, password).withLanguage(langByGroup.await()) }
            }
            val vod = async {
                stageSection(sourceId, Kinds.VOD, SECTION_VOD, optional = true, missing,
                    fetch = { xtreamClient.vodStreams(server.scheme, server.host, server.port, username, password, it) },
                ) { it.toVodEntity(sourceId, server, username, password).withLanguage(langByGroup.await()) }
            }
            val series = async {
                stageSection(sourceId, Kinds.SERIES, SECTION_SERIES, optional = true, missing,
                    fetch = { xtreamClient.series(server.scheme, server.host, server.port, username, password, it) },
                ) { it.toSeriesEntity(sourceId).withLanguage(langByGroup.await()) }
            }
            categoriesDeferred.await() to (live.await() + vod.await() + series.await())
        }

        emit(SourceSyncPhase.Progress(SyncStep.IMPORTING, stagedCount))
        // Las secciones que el servidor no devolvió conservan sus filas
        // anteriores: un fallo transitorio no debe borrar contenido ya importado.
        // Las secciones no entregadas (fallo o respuesta vacía) conservan
        // sus filas anteriores: un fallo transitorio no borra contenido ya
        // importado. El mapa es explícito: cualquier sección puede faltar.
        val keptKinds = missing.mapNotNull { section ->
            when (section) {
                SECTION_LIVE -> Kinds.LIVE
                SECTION_VOD -> Kinds.VOD
                SECTION_SERIES -> Kinds.SERIES
                else -> null
            }
        }.toSet()
        replaceCatalog(sourceId, categories, userAgent = null, keepKinds = keptKinds)
        ensureActiveSource(sourceId)
        emit(SourceSyncPhase.Done(sourceId, missing))
        }
    }.flowOn(dispatchers.io)

    /**
     * Vuelca una colección Xtream en `channels_staging` lote a lote conforme
     * el cliente la entrega. Si una sección opcional falla a mitad del
     * recorrido se descartan sus filas parciales y, tras un reintento, se
     * marca en [missing] para conservar las filas anteriores (mismo contrato
     * que [optionalCatalog]). Una respuesta OK pero sin elementos también se
     * marca: un `[]` transitorio no debe borrar un catálogo ya importado.
     * Devuelve cuántas filas quedaron staged.
     */
    private suspend fun <T> stageSection(
        sourceId: Long,
        kind: String,
        section: String,
        optional: Boolean,
        missing: MutableSet<String>,
        fetch: suspend (suspend (List<T>) -> Unit) -> Unit,
        toEntity: suspend (T) -> ChannelEntity,
    ): Int {
        repeat(2) { attempt ->
            // Contador por intento: si el primero vuelca parcial y el segundo
            // llega vacío, un acumulado global ocultaría el resultado real.
            var staged = 0
            try {
                fetch { batch ->
                    val rows = ArrayList<ChannelStagingEntity>(batch.size)
                    for (item in batch) rows += toEntity(item).toStaging()
                    channelDao.insertStaging(rows)
                    staged += batch.size
                }
                if (staged == 0) missing += section
                return staged
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!optional) throw e
                // Rollback de la sección: sin limpiar, un reintento mezclaría
                // filas parciales o el merge conservaría un catálogo truncado.
                channelDao.clearStagingByKind(sourceId, kind)
                if (attempt == 0) {
                    Log.w(TAG, "Catálogo $section falló, reintentando", e)
                    delay(1_500)
                } else {
                    Log.w(TAG, "Catálogo opcional Xtream no disponible: $section", e)
                    missing += section
                }
            }
        }
        return 0
    }

    /**
     * VOD/series son opcionales en Xtream: un fallo devuelve null (tras un
     * reintento) para distinguir "el panel no tiene esta sección" de "el
     * servidor no respondió".
     */
    private suspend fun <T> optionalCatalog(name: String, block: suspend () -> List<T>): List<T>? {
        repeat(2) { attempt ->
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 0) {
                    Log.w(TAG, "Catálogo $name falló, reintentando", e)
                    delay(1_500)
                } else {
                    Log.w(TAG, "Catálogo opcional Xtream no disponible: $name", e)
                }
            }
        }
        return null
    }

    private suspend fun importPlaylist(
        sourceId: Long,
        reader: BufferedReader,
        onProgress: suspend (Int) -> Unit,
    ) = syncMutex.withLock {
        val categories = linkedMapOf<String, CategoryEntity>()
        var userAgent: String? = null
        var epgUrl: String? = null
        var count = 0
        // Descarta restos de una importación anterior interrumpida.
        channelDao.clearStaging(sourceId)
        val batch = ArrayList<ChannelStagingEntity>(BATCH_SIZE)
        val iterator = M3uParser().parse(reader) { epgUrl = it }.iterator()

        while (iterator.hasNext()) {
            val parsed = iterator.next()
            val kind = M3uContentClassifier.classify(parsed)
            userAgent = userAgent ?: parsed.userAgent
            addCategory(categories, sourceId, parsed.groupTitle, kind)
            // Prioridad: tvg-country > idioma del grupo > prefijo/alfabeto del nombre.
            val groupKey = parsed.groupTitle?.let { categoryKey(kind, it) }
            val language = parsed.countryCode()
                ?: groupKey?.let { categories[it]?.language }?.takeIf { it.isNotBlank() }
                ?: LanguageTag.detect(parsed.name)
            batch += parsed.toStagingEntity(sourceId, kind).copy(language = language)
            count++
            if (batch.size == BATCH_SIZE) {
                channelDao.insertStaging(batch)
                batch.clear()
                onProgress(count)
            }
        }

        if (count == 0) throw EmptyPlaylistException()
        if (batch.isNotEmpty()) {
            channelDao.insertStaging(batch)
            onProgress(count)
        }
        replaceCatalog(sourceId, categories.values.toList(), userAgent, epgUrl)
        ensureActiveSource(sourceId)
    }

    private suspend fun cleanupFailedFileImport(sourceId: Long?, file: File?) {
        cleanupFailedImport(sourceId)
        file?.let(playlistFiles::delete)
    }

    // Las filas de staging no mueren con la fuente: sin este borrado cada alta
    // fallida deja un volcado huérfano por cada intento.
    private suspend fun cleanupFailedImport(sourceId: Long?) {
        if (sourceId != null) {
            channelDao.clearStaging(sourceId)
            categoryDao.clearStaging(sourceId)
            sourceDao.deleteById(sourceId)
        }
    }

    /**
     * Funde el catálogo volcado en las tablas de staging en una transacción.
     * El merge por (sourceId, externalId) conserva los ids de canales y
     * categorías —favoritos, historial de reproducción y bloqueos sobreviven
     * a la resincronización— y sólo reescribe las filas que cambiaron.
     */
    private suspend fun replaceCatalog(
        sourceId: Long,
        categories: List<CategoryEntity>,
        userAgent: String?,
        epgUrl: String? = null,
        keepKinds: Set<String> = emptySet(),
    ) {
        database.withTransaction {
            categoryDao.clearStaging(sourceId)
            categoryDao.insertStaging(categories.map { it.toStaging() })
            categoryDao.mergeStagedUpdates(sourceId)
            categoryDao.insertStagedNew(sourceId)
            if (keepKinds.isEmpty()) {
                categoryDao.deleteAbsent(sourceId)
            } else {
                categoryDao.deleteAbsentExcept(sourceId, keepKinds)
            }
            // Las categorías ya son definitivas: el LEFT JOIN del merge de
            // canales resuelve categoryId contra las filas recién fundidas.
            channelDao.mergeStagedUpdates(sourceId)
            channelDao.insertStagedNew(sourceId)
            if (keepKinds.isEmpty()) {
                channelDao.deleteAbsent(sourceId)
            } else {
                channelDao.deleteAbsentExcept(sourceId, keepKinds)
            }
            channelDao.clearStaging(sourceId)
            categoryDao.clearStaging(sourceId)
            if (userAgent != null || epgUrl != null) {
                sourceDao.findById(sourceId)?.let {
                    sourceDao.update(
                        it.copy(
                            userAgent = userAgent ?: it.userAgent,
                            epgUrl = epgUrl ?: it.epgUrl,
                        )
                    )
                }
            }
            sourceDao.markSynced(sourceId, System.currentTimeMillis())
        }
    }

    private suspend fun ensureM3uSource(url: String, displayName: String?): Long {
        sourceDao.findByUrl(url)?.let { return it.id }
        val host = url.toHttpUrlOrNull()?.host ?: url
        return sourceDao.insert(
            SourceEntity(
                type = SourceTypes.M3U_URL,
                name = displayName?.takeIf { it.isNotBlank() } ?: host,
                url = url,
                isActive = sourceDao.count() == 0,
            )
        )
    }

    private suspend fun ensureM3uFile(file: File, displayName: String?): Long =
        sourceDao.insert(
            SourceEntity(
                type = SourceTypes.M3U_FILE,
                name = displayName?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                url = file.absolutePath,
                isActive = sourceDao.count() == 0,
            )
        )

    private suspend fun ensureXtreamSource(server: ParsedServer, username: String, password: String, displayName: String?): Long {
        val existing = sourceDao.findAccount(SourceTypes.XTREAM, server.host, username)
        val isFirst = sourceDao.count() == 0
        if (existing != null) {
            sourceDao.update(
                existing.copy(
                    url = server.baseUrl,
                    passwordEnc = credentialCrypto.encrypt(password),
                    isActive = existing.isActive || isFirst,
                )
            )
            return existing.id
        }
        return sourceDao.insert(
            SourceEntity(
                type = SourceTypes.XTREAM,
                name = displayName?.takeIf { it.isNotBlank() } ?: username,
                url = server.baseUrl,
                host = server.host,
                port = server.port,
                username = username,
                passwordEnc = credentialCrypto.encrypt(password),
                isActive = isFirst,
            )
        )
    }

    private suspend fun ensureActiveSource(sourceId: Long) {
        if (sourceDao.observeActive().first() == null) {
            sourceDao.setActive(sourceId)
        }
    }

    private fun parseServer(input: String): ParsedServer? {
        val raw = input.trim()
        if (raw.isBlank()) return null
        val withScheme = when {
            raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
            else -> "http://$raw"
        }
        val url = withScheme.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        return ParsedServer(url.scheme, url.host, url.port)
    }

    private class EmptyPlaylistException : IllegalArgumentException()

    private companion object {
        const val TAG = "SourceRepository"
        const val BATCH_SIZE = 500
        const val SECTION_LIVE = "live"
        const val SECTION_VOD = "vod"
        const val SECTION_SERIES = "series"
    }
}
