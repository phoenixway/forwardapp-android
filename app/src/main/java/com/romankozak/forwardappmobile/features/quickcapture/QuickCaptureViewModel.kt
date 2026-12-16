package com.romankozak.forwardappmobile.features.quickcapture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.data.repository.InboxRepository
import com.romankozak.forwardappmobile.data.orientation.CanonicalSemanticTagRepository
import com.romankozak.forwardappmobile.data.repository.TagCatalogRepository
import com.romankozak.forwardappmobile.domain.tags.buildHashTagCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class QuickCaptureViewModel @Inject constructor(
    private val inbox: InboxRepository,
    private val savedState: SavedStateHandle,
    catalog: TagCatalogRepository,
    semanticTags: CanonicalSemanticTagRepository,
) : ViewModel() {
    // Only the open picker collects this catalog. Include earlier quick captures.
    val tagCatalog: Flow<List<String>> by lazy {
        combine(
            catalog.tags,
            inbox.getInboxRecordsStream(SystemContexts.INBOX.raw),
            semanticTags.observeAllTags(),
        ) { known, records, semantic ->
            buildHashTagCatalog(
                texts = records.asSequence().map { it.text },
                explicitTags = known.asSequence() + semantic.values.asSequence().flatten(),
            )
        }.flowOn(Dispatchers.Default)
    }

    val text = savedState.getStateFlow("quickCaptureText", "")
    private val mutableSaving = MutableStateFlow(false)
    val saving = mutableSaving.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message = mutableMessage.asStateFlow()

    fun edit(value: String) {
        if (!mutableSaving.value) {
            savedState["quickCaptureText"] = value
            mutableMessage.value = null
        }
    }

    fun capture() {
        val value = text.value.trim()
        if (mutableSaving.value || value.isEmpty()) return
        mutableSaving.value = true
        mutableMessage.value = null
        viewModelScope.launch {
            try {
                inbox.addInboxRecord(value, SystemContexts.INBOX.raw)
                savedState["quickCaptureText"] = ""
                mutableMessage.value = "Збережено в Inbox"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableMessage.value = "Не вдалося зберегти. Чернетка доступна для повторної спроби."
            } finally {
                mutableSaving.value = false
            }
        }
    }
}
