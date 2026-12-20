package com.iptv.feature.epg.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.iptv.core.common.prefs.AppPreferences
import com.iptv.core.storage.dao.GuideChannelRow
import com.iptv.core.storage.dao.GuideRow
import com.iptv.core.storage.dao.GuideSort
import com.iptv.core.storage.dao.ProgrammeDao
import com.iptv.core.storage.dao.SourceDao
import com.iptv.feature.epg.data.EpgRepository
import com.iptv.feature.epg.data.EpgSyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
@HiltViewModel
class GuideViewModel @Inject constructor(
    sourceDao: SourceDao,
    private val programmeDao: ProgrammeDao,
    private val repository: EpgRepository,
    private val prefs: AppPreferences,
) : ViewModel() {

    /** Filtro de la guía, persistido en ajustes para recordar la elección. */
    data class GuideFilter(
        val favoritesOnly: Boolean = false,
        val sort: GuideSort = GuideSort.PROVIDER,
    )

    val filter: StateFlow<GuideFilter> = combine(
        prefs.guideFavoritesOnly,
        prefs.guideSort,
    ) { favoritesOnly, sort ->
        GuideFilter(
            favoritesOnly = favoritesOnly,
            sort = sort?.let { runCatching { GuideSort.valueOf(it) }.getOrNull() }
                ?: GuideSort.PROVIDER,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, Long.MAX_VALUE), GuideFilter())

    private data class GuidePagingKey(
        val sourceId: Long,
        val favoritesOnly: Boolean,
        val sort: GuideSort,
    )

    private val pagingFlows = LinkedHashMap<GuidePagingKey, Flow<PagingData<GuideChannelRow>>>()

    private fun pagingFlow(key: GuidePagingKey): Flow<PagingData<GuideChannelRow>> {
        while (pagingFlows.size >= 8) {
            pagingFlows.remove(pagingFlows.keys.first())
        }
        return pagingFlows.getOrPut(key) {
            Pager(
                PagingConfig(pageSize = 40, initialLoadSize = 80),
            ) {
                programmeDao.guideChannelsPaged(
                    key.sourceId,
                    key.favoritesOnly,
                    key.sort.name,
                )
            }.flow.cachedIn(viewModelScope)
        }
    }

    /**
     * Canales de la guía paginados: la primera página pinta sin esperar al
     * recorrido completo (antes una única consulta materializaba la lista
     * entera — latencia de primer frame en fuentes grandes).
     */
    val channels: Flow<PagingData<GuideChannelRow>> = combine(
        sourceDao.observeActive(),
        filter,
    ) { source, f -> source to f }
        .distinctUntilChanged()
        .flatMapLatest { (source, f) ->
            if (source == null) {
                emptyFlow()
            } else {
                programmeDao.observeHasProgrammes(source.id)
                    .distinctUntilChanged()
                    .flatMapLatest { has ->
                        if (!has) {
                            flowOf(PagingData.empty())
                        } else {
                            pagingFlow(GuidePagingKey(source.id, f.favoritesOnly, f.sort))
                        }
                    }
            }
        }

    /** Programa en curso/siguiente por canal, para componer cada fila sin consulta propia. */
    val guideByChannel: StateFlow<Map<Long, GuideRow>> = sourceDao.observeActive()
        .distinctUntilChanged()
        .flatMapLatest { source ->
            if (source == null) {
                flowOf(emptyMap())
            } else {
                programmeDao.observeHasProgrammes(source.id)
                    .distinctUntilChanged()
                    .flatMapLatest { has ->
                        if (!has) flowOf(emptyMap()) else guideMap(source.id)
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, Long.MAX_VALUE), emptyMap())

    // Orígenes para los que ya se disparó la descarga automática: una vez por
    // fuente y sesión (un fallo no debe reintentar en bucle al recomponer).
    private val autoSyncedSources = mutableSetOf<Long>()

    init {
        viewModelScope.launch {
            sourceDao.observeActive()
                .map { it?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { syncState.value = null }
        }
        // Si la guía está vacía al entrar en la pestaña (o tras abrir la app
        // sin datos EPG), la descarga arranca sola en segundo plano — el
        // usuario no debería tener que pulsar "Sincronizar" a mano.
        viewModelScope.launch {
            sourceDao.observeActive()
                .flatMapLatest { source ->
                    if (source == null) {
                        flowOf(null)
                    } else {
                        programmeDao.observeHasProgrammes(source.id)
                            .map { source.id to it }
                    }
                }
                .collect { pair ->
                    val (sourceId, has) = pair ?: return@collect
                    if (!has && autoSyncedSources.add(sourceId)) sync()
                }
        }
    }

    /**
     * Recalcula sólo cuando la guía puede cambiar: al llegar el borde de un
     * programa (fin del actual / inicio del siguiente) o cuando la tabla se
     * reescribe (importación EPG, detectada por la marca de agua). Sin sondeo
     * fijo: la pantalla anima el progreso con su propio reloj.
     */
    private fun guideMap(sourceId: Long): Flow<Map<Long, GuideRow>> = flow {
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            val rows = programmeDao.guideSnapshot(sourceId, now)
            emit(rows.associateBy(GuideRow::channelId))
            val wakeIn = rows.asSequence()
                .flatMap { sequenceOf(it.currentEndUtc, it.nextStartUtc) }
                .filterNotNull()
                .map { it - now }
                .filter { it > 0 }
                .minOrNull() ?: MAX_TICK_MS
            withTimeoutOrNull(wakeIn.coerceIn(MIN_TICK_MS, MAX_TICK_MS)) {
                programmeDao.observeWatermark(sourceId).drop(1).debounce(5_000).first()
            }
        }
    }.flowOn(Dispatchers.Default)

    val syncState = MutableStateFlow<EpgSyncState?>(null)

    fun sync() {
        if (syncState.value is EpgSyncState.Progress) return
        viewModelScope.launch {
            repository.syncActive().collect { syncState.value = it }
        }
    }

    fun toggleFavorites() {
        prefs.setGuideFavoritesOnly(!filter.value.favoritesOnly)
    }

    fun selectSort(sort: GuideSort) {
        prefs.setGuideSort(sort.name)
    }

    private companion object {
        /** Sueño mínimo entre recálculos y techo cuando no hay borde próximo. */
        const val MIN_TICK_MS = 1_000L
        const val MAX_TICK_MS = 10 * 60_000L
    }
}
