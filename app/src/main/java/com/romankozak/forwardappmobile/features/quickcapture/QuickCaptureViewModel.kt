package com.romankozak.forwardappmobile.features.quickcapture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.data.repository.InboxRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class QuickCaptureViewModel @Inject constructor(
    private val inbox: InboxRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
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
