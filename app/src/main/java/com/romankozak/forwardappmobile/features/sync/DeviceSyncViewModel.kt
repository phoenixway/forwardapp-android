package com.romankozak.forwardappmobile.features.sync

import com.romankozak.forwardappmobile.R
import com.romankozak.forwardappmobile.core.sync.WorkspaceLifecycleConflict
import com.romankozak.forwardappmobile.core.sync.WorkspaceLifecycleChoices
import com.romankozak.forwardappmobile.core.sync.WorkspaceReviewRequired
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflicts
import com.romankozak.forwardappmobile.data.workspace.WorkspacePreferenceConflict
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.workspace.WorkspacePresentationPreferencesSnapshot
import android.app.Application
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.romankozak.forwardappmobile.data.repository.SettingsRepository
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncPeer
import com.romankozak.forwardappmobile.data.repository.WifiAutoSyncSettingsStore
import com.romankozak.forwardappmobile.features.contexts.ui.context_hierarchy_screen.usecases.SyncUseCase
import com.romankozak.forwardappmobile.sync.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class DeviceSyncUiState(
    val workspaceConflicts: List<WorkspaceLifecycleConflict> = emptyList(),
    val preferenceConflicts: List<WorkspacePreferenceConflict> = emptyList(),
    val peers: List<WifiAutoSyncPeer> = emptyList(),
    val autoSyncEnabled: Boolean = false,
    val localConnectionEnabled: Boolean = false,
    val listenerStatus: WifiSyncStatus = WifiSyncStatus.Disabled,
    val localAddress: String? = null,
    val localPort: Int = 8080,
    val localKey: String = "",
    val exchangePhases: Map<String, WifiPeerExchangePhase> = emptyMap(),
    val message: String? = null,
    val preparingDiagnostics: Boolean = false,
    val diagnosticsPeerId: String? = null,
    val diagnostics: SyncDiagnosticsPreview? = null,
)

data class SyncDiagnosticsPreview(val source: String, val dump: SyncDiagnosticsDump)

@HiltViewModel
class DeviceSyncViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val store: WifiAutoSyncSettingsStore,
    private val syncRepository: SyncRepository,
    private val journal: WifiSyncEventJournal,
    private val syncUseCase: SyncUseCase,
    private val application: Application,
    private val diagnosticsService: SyncDiagnosticsService,
    private val conflicts: WorkspacePreferenceConflicts,
    private val lifecycleChoices: WorkspaceLifecycleChoices,
) : ViewModel() {
    private val _state = MutableStateFlow(DeviceSyncUiState())
    val state = _state.asStateFlow()
    private val _events = MutableStateFlow<List<WifiSyncEvent>>(emptyList())
    val events = _events.asStateFlow()
    private val _shareIntent = MutableStateFlow<Intent?>(null)
    val shareIntent = _shareIntent.asStateFlow()

    init {
        viewModelScope.launch { lifecycleChoices.observe().collect { rows -> _state.update { it.copy(workspaceConflicts = rows) } } }
        viewModelScope.launch { conflicts.observe().collect { rows -> _state.update { it.copy(preferenceConflicts = rows) } } }
        viewModelScope.launch {
            settings.ensureWifiSyncServerKey()
            settings.wifiSyncPrimaryPeerFlow.collect { refreshPeers() }
        }
        viewModelScope.launch { store.extraPeersFlow.collect { refreshPeers() } }
        viewModelScope.launch { store.primaryEnabledFlow.collect { refreshPeers() } }
        viewModelScope.launch { store.primaryNameFlow.collect { refreshPeers() } }
        viewModelScope.launch { store.enabledFlow.collect { enabled -> _state.update { it.copy(autoSyncEnabled = enabled) } } }
        viewModelScope.launch { settings.wifiSyncServerEnabledFlow.collect { enabled -> _state.update { it.copy(localConnectionEnabled = enabled) } } }
        viewModelScope.launch { settings.wifiSyncServerKeyFlow.collect { key -> _state.update { it.copy(localKey = key) } } }
        viewModelScope.launch { settings.wifiSyncPortFlow.collect { port -> _state.update { it.copy(localPort = port) } } }
        viewModelScope.launch { syncUseCase.syncUiState.collect { sync -> _state.update { it.copy(listenerStatus = sync.syncStatus) } } }
        viewModelScope.launch { journal.eventsFlow.collect { entries -> _events.value = entries } }
        viewModelScope.launch { wifiPeerExchanges.states.collect { phases -> _state.update { it.copy(exchangePhases = phases) } } }
        refreshLocalAddress()
    }

    fun chooseWorkspace(row: WorkspaceLifecycleConflict, delete: Boolean) = viewModelScope.launch {
        val message = try {
            if (lifecycleChoices.choose(row, delete)) R.string.sync_preference_resolved else R.string.sync_preference_stale
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            R.string.sync_preference_failed
        }
        _state.update { it.copy(message = application.getString(message)) }
    }

    fun choosePreference(conflict: WorkspacePreferenceConflict, chosen: WorkspacePresentationPreferencesSnapshot) =
        viewModelScope.launch {
            val message = try {
                if (conflicts.resolve(conflict, chosen)) R.string.sync_preference_resolved
                else R.string.sync_preference_stale
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                R.string.sync_preference_failed
            }
            _state.update { it.copy(message = application.getString(message)) }
        }

    private suspend fun refreshPeers() {
        val (address, key) = settings.wifiSyncPrimaryPeerFlow.first()
        val primaryEnabled = store.primaryEnabledFlow.first()
        val primaryName = store.primaryNameFlow.first()
        val primary = if (address.isNotBlank() || key.isNotBlank()) {
            listOf(WifiAutoSyncPeer("primary", primaryName, address, key, primaryEnabled))
        } else emptyList()
        _state.update { it.copy(peers = primary + store.extraPeersFlow.first()) }
    }

    fun refreshLocalAddress() {
        _state.update { it.copy(localAddress = currentWifiIpv4Address(application)) }
    }

    fun refreshConnectionAddress() {
        refreshLocalAddress()
        syncUseCase.refreshWifiServerAddress()
    }

    fun setLocalConnectionEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.saveWifiSyncServerEnabled(enabled) }
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            store.setEnabled(enabled)
            if (enabled) settings.saveWifiSyncServerEnabled(true)
        }
    }

    fun savePeer(peer: WifiAutoSyncPeer) = viewModelScope.launch {
        val port = peer.address.substringAfterLast(':', "").toIntOrNull()
        if (peer.address.substringBefore(':').isBlank() || port == null || port !in 1..65535 || peer.key.isBlank()) {
            _state.update { it.copy(message = "Вкажіть адресу іншого пристрою у форматі IP:порт і його ключ") }
            return@launch
        }
        runCatching {
            if (peer.id == "primary") {
                settings.saveWifiSyncPeerConnection(peer.address, peer.key)
                store.setPrimaryEnabled(peer.enabled)
                store.setPrimaryName(peer.name)
            } else {
                store.upsertExtraPeer(peer.copy(name = peer.name.ifBlank { peer.address }))
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            _state.update { it.copy(message = error.message ?: "Не вдалося зберегти пристрій") }
        }
    }

    fun newPeer(name: String, address: String, key: String) =
        savePeer(WifiAutoSyncPeer(UUID.randomUUID().toString(), name, address, key))

    fun removePeer(peer: WifiAutoSyncPeer) = viewModelScope.launch {
        if (peer.id == "primary") settings.saveWifiSyncPeerConnection("", "")
        else store.removeExtraPeer(peer.id)
    }

    fun setPeerAutoSync(peer: WifiAutoSyncPeer, enabled: Boolean) = viewModelScope.launch {
        if (peer.id == "primary") store.setPrimaryEnabled(enabled)
        else store.setExtraPeerEnabled(peer.id, enabled)
    }

    fun fetchDiagnostics(peer: WifiAutoSyncPeer) = viewModelScope.launch {
        if (_state.value.preparingDiagnostics) return@launch
        _state.update { it.copy(preparingDiagnostics = true, diagnosticsPeerId = peer.id, message = null) }
        try {
            val dump = diagnosticsService.fetch(peer)
            _state.update { it.copy(diagnostics = SyncDiagnosticsPreview(peer.name.ifBlank { peer.address }, dump)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _state.update { it.copy(message = "Дамп «${peer.name.ifBlank { peer.address }}»: ${wifiSyncErrorMessage(error)}") }
        } finally {
            _state.update { it.copy(preparingDiagnostics = false, diagnosticsPeerId = null) }
        }
    }

    fun shareDiagnostics(dump: SyncDiagnosticsDump? = null) = viewModelScope.launch {
        if (_state.value.preparingDiagnostics) return@launch
        _state.update { it.copy(preparingDiagnostics = true, message = null) }
        try {
            _shareIntent.value = prepareSyncDiagnosticsShare(application, dump ?: diagnosticsService.localDump())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _state.update { it.copy(message = "Не вдалося підготувати файл діагностики") }
        } finally {
            _state.update { it.copy(preparingDiagnostics = false) }
        }
    }

    fun dismissDiagnostics() { _state.update { it.copy(diagnostics = null) } }

    fun onDiagnosticsShareHandled(failed: Boolean) {
        _shareIntent.value = null
        if (failed) _state.update { it.copy(message = "Не вдалося відкрити меню поширення файлу") }
    }

    fun syncNow(peer: WifiAutoSyncPeer) = viewModelScope.launch {
        if (wifiPeerExchanges.isBusy(peer.address)) return@launch
        _state.update { it.copy(message = null) }
        try {
            exchangeFullSnapshotWithJournal(syncRepository, peer, journal, "Вручну")
            val pending = conflicts.observe().first().isNotEmpty()
            _state.update { it.copy(message = if (pending) application.getString(R.string.sync_preference_received)
                else "${peer.name}: синхронізовано") }
        } catch (error: TimeoutCancellationException) {
            _state.update { it.copy(message = "Час очікування вичерпано. Перевірте Wi‑Fi, адресу й приймання на іншому пристрої.") }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val message = if (error is WorkspaceReviewRequired) application.getString(R.string.sync_owner_pending)
                else wifiSyncErrorMessage(error)
            _state.update { it.copy(message = message) }
        }
    }
}
