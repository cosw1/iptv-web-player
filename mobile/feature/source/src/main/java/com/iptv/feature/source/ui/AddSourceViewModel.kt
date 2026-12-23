package com.iptv.feature.source.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iptv.feature.source.R
import com.iptv.feature.source.data.SourceRepository
import com.iptv.feature.source.domain.SourceError
import com.iptv.feature.source.domain.SourceSyncPhase
import com.iptv.feature.source.domain.SyncStep
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ServerOption(val label: String, val url: String)

val PREDEFINED_SERVERS = listOf(
    ServerOption("Mas TV", "http://mtv.bo:80"),
    ServerOption("GX MAX", "http://gxmax.biz:80"),
    ServerOption("ZONA TV", "https://flowpremium.digital:2087")
)

@HiltViewModel
class AddSourceViewModel @Inject constructor(
    private val repository: SourceRepository,
) : ViewModel() {

    enum class Tab { M3U, XTREAM }

    data class UiState(
        val tab: Tab = Tab.XTREAM,
        val selectedServerIndex: Int = 0,
        val listName: String = "",
        val listUrl: String = "",
        val server: String = PREDEFINED_SERVERS[0].url,
        val username: String = "",
        val password: String = "",
        val accountName: String = PREDEFINED_SERVERS[0].label,
        val showPassword: Boolean = false,
        val busy: Boolean = false,
        val step: SyncStep? = null,
        val count: Int = 0,
        @StringRes val errorRes: Int? = null,
        val completedSourceId: Long? = null,
        val partialDoneSourceId: Long? = null,
        val partialSections: List<Int> = emptyList(),
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var job: Job? = null

    fun onServerSelect(index: Int) {
        val chosen = PREDEFINED_SERVERS.getOrNull(index) ?: return
        _uiState.update {
            it.copy(
                selectedServerIndex = index,
                server = chosen.url,
                accountName = chosen.label,
                errorRes = null
            )
        }
    }

    fun onTabSelect(tab: Tab) = _uiState.update { it.copy(tab = tab, errorRes = null) }
    fun onListNameChange(value: String) = _uiState.update { it.copy(listName = value) }
    fun onListUrlChange(value: String) = _uiState.update { it.copy(listUrl = value) }
    fun onServerChange(value: String) = _uiState.update { it.copy(server = value) }
    fun onUsernameChange(value: String) = _uiState.update { it.copy(username = value) }
    fun onPasswordChange(value: String) = _uiState.update { it.copy(password = value) }
    fun onAccountNameChange(value: String) = _uiState.update { it.copy(accountName = value) }
    fun onTogglePassword() = _uiState.update { it.copy(showPassword = !it.showPassword) }

    fun loginXtream() {
        val state = _uiState.value
        val activeServer = PREDEFINED_SERVERS.getOrNull(state.selectedServerIndex) ?: PREDEFINED_SERVERS[0]
        launchImport {
            repository.addXtream(
                server = activeServer.url,
                username = state.username,
                password = state.password,
                displayName = activeServer.label,
            )
        }
    }

    fun addM3uList() {
        val state = _uiState.value
        launchImport { repository.addM3uUrl(state.listUrl, state.listName) }
    }

    fun addM3uFile(uriString: String) {
        launchImport { repository.addM3uFile(uriString, "") }
    }

    fun addDemoList(displayName: String) {
        launchImport { repository.addM3uUrl(DEMO_URL, displayName) }
    }

    private fun launchImport(block: () -> kotlinx.coroutines.flow.Flow<SourceSyncPhase>) {
        job?.cancel()
        _uiState.update {
            it.copy(
                busy = true,
                errorRes = null,
                step = SyncStep.CONNECTING,
                count = 0,
                completedSourceId = null,
            )
        }
        job = viewModelScope.launch {
            block().collect { phase ->
                when (phase) {
                    is SourceSyncPhase.Progress ->
                        _uiState.update { it.copy(step = phase.step, count = phase.count) }

                    is SourceSyncPhase.Done ->
                        if (phase.missingSections.isEmpty()) {
                            _uiState.update { it.copy(busy = false, step = null, completedSourceId = phase.sourceId) }
                        } else {
                            _uiState.update {
                                it.copy(
                                    busy = false,
                                    step = null,
                                    partialDoneSourceId = phase.sourceId,
                                    partialSections = phase.missingSections.map(::sectionLabelRes),
                                )
                            }
                        }

                    is SourceSyncPhase.Failed ->
                        _uiState.update { it.copy(busy = false, step = null, errorRes = phase.error.toRes()) }
                }
            }
        }
    }

    fun confirmDone() {
        val id = _uiState.value.partialDoneSourceId ?: return
        _uiState.update { it.copy(partialDoneSourceId = null, completedSourceId = id) }
    }

    @StringRes
    private fun SourceError.toRes(): Int = when (this) {
        SourceError.InvalidUrl -> R.string.source_error_invalid_url
        SourceError.Network -> R.string.source_error_network
        SourceError.InvalidCredentials -> R.string.source_error_credentials
        is SourceError.AccountInactive -> R.string.source_error_inactive
        SourceError.EmptyPlaylist -> R.string.source_error_empty
        SourceError.FileAccess -> R.string.source_error_file_access
        SourceError.NotFound -> R.string.source_error_not_found
        SourceError.Unknown -> R.string.source_error_unknown
    }

    override fun onCleared() {
        job?.cancel()
        super.onCleared()
    }

    private companion object {
        const val DEMO_URL = "https://github.io"
    }
}
