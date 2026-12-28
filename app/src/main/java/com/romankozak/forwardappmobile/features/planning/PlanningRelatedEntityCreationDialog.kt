package com.romankozak.forwardappmobile.features.planning

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceOwner
import com.romankozak.forwardappmobile.data.planning.PlanningRelatedEntityCreationRepository
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityClass
import com.romankozak.forwardappmobile.features.entitybrowser.displayLabel
import com.romankozak.forwardappmobile.features.semantic.creatableOrientationKinds
import com.romankozak.forwardappmobile.features.semanticcreation.OrientationKindSelector
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal data class RelatedEntityCreationState(
    val name: String = "",
    val entityClass: CanonicalEntityClass = CanonicalEntityClass.ORIENTATION,
    val kind: OrientationKind? = null,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val canCreate get() = !busy && name.isNotBlank() &&
        (entityClass != CanonicalEntityClass.ORIENTATION || kind in creatableOrientationKinds)
}

@HiltViewModel
internal class PlanningRelatedEntityCreationViewModel @Inject constructor(
    private val repository: PlanningRelatedEntityCreationRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    val state = MutableStateFlow(RelatedEntityCreationState())
    fun reset() { if (!state.value.busy) state.value = RelatedEntityCreationState() }
    fun name(value: String) { if (!state.value.busy) state.value = state.value.copy(name = value, error = null) }
    fun entityClass(value: CanonicalEntityClass) { if (!state.value.busy) state.value = state.value.copy(entityClass = value, error = null) }
    fun kind(value: OrientationKind) { if (!state.value.busy) state.value = state.value.copy(kind = value, error = null) }
    fun create(owner: PlanningReferenceOwner, onCreated: () -> Unit) {
        val request = state.value
        if (!request.canCreate) return
        state.value = request.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                repository.createAndAttach(
                    owner, request.entityClass, request.name, request.kind,
                    forward = savedState.editFutureReferences(owner.id),
                )
                state.value = RelatedEntityCreationState()
                onCreated()
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                state.value = request.copy(error = failure.message ?: "Не вдалося створити та пов’язати сутність")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanningRelatedEntityCreationDialog(
    owner: PlanningReferenceOwner,
    onDismiss: () -> Unit,
    onCreated: () -> Unit,
) {
    val model: PlanningRelatedEntityCreationViewModel = hiltViewModel(key = "related-entity-create:${owner.kind}:${owner.id}")
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.reset() }
    AlertDialog(
        onDismissRequest = { if (!state.busy) onDismiss() },
        title = { Text("Створити й пов’язати сутність") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = state.name, onValueChange = model::name,
                    label = { Text("Назва") }, enabled = !state.busy, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CanonicalEntityClass.entries.forEach { entityClass ->
                        FilterChip(selected = state.entityClass == entityClass, enabled = !state.busy,
                            onClick = { model.entityClass(entityClass) }, label = { Text(entityClass.displayLabel()) })
                    }
                }
                if (state.entityClass == CanonicalEntityClass.ORIENTATION) {
                    OrientationKindSelector(state.kind, !state.busy, model::kind)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = state.canCreate, onClick = { model.create(owner, onCreated) }) {
                if (state.busy) CircularProgressIndicator(Modifier.size(20.dp)) else Text("Створити й додати")
            }
        },
        dismissButton = { TextButton(enabled = !state.busy, onClick = onDismiss) { Text("Скасувати") } },
    )
}
