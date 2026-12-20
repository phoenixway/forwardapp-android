package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan.tasklist

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceOwnerKind
import com.romankozak.forwardappmobile.core.data.models.entities.planning.PlanningReferenceTargetKind
import com.romankozak.forwardappmobile.core.di.DefaultDispatcher
import com.romankozak.forwardappmobile.core.navigation.DefaultNavigationDispatcher
import com.romankozak.forwardappmobile.data.entitybrowser.CanonicalEntityCatalogRepository
import com.romankozak.forwardappmobile.data.orientation.OrientationDao
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityRef
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntitySummary
import com.romankozak.forwardappmobile.features.entitybrowser.displayLabel
import com.romankozak.forwardappmobile.features.planning.*
import com.romankozak.forwardappmobile.ui.components.listitem.UnifiedMetaChip
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.*

@HiltViewModel
class DayTaskReferenceBadgesViewModel @Inject constructor(
    references: CanonicalPlanningReferenceRepository,
    catalog: CanonicalEntityCatalogRepository,
    orientationDao: OrientationDao,
    private val navigation: DefaultNavigationDispatcher,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) : ViewModel() {
    internal val snapshot = observePlanningReferenceBadges(
        references, catalog, orientationDao, PlanningReferenceOwnerKind.DAY_TASK,
        targetKinds = PlanningReferenceTargetKind.entries.toSet(),
    )
        .flowOn(dispatcher).catch { emit(PlanningReferenceBadgeSnapshot()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanningReferenceBadgeSnapshot())

    fun open(ref: CanonicalEntityRef) {
        snapshot.value.destination(ref)?.let(navigation::navigate)
    }
}

internal data class DayTaskReferenceBadgesUi(
    val byTask: Map<String, CanonicalEntitySummary>,
    val relatedByTask: Map<String, List<CanonicalEntitySummary>>,
    val onOpen: (CanonicalEntityRef) -> Unit,
)

@Composable
internal fun rememberDayTaskReferenceBadges(): DayTaskReferenceBadgesUi {
    val model: DayTaskReferenceBadgesViewModel = hiltViewModel()
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    return remember(model, snapshot) { DayTaskReferenceBadgesUi(snapshot.sources, snapshot.related, model::open) }
}

@Composable
internal fun DayTaskEntityReferenceBadges(
    source: CanonicalEntitySummary?,
    related: List<CanonicalEntitySummary>,
    onOpen: (CanonicalEntityRef) -> Unit,
) {
    source?.let { entity ->
        PlanningEntityReferenceBadge(entity) { onOpen(entity.ref) }
    }
    if (related.isEmpty()) return
    related.singleOrNull()?.let { entity ->
        PlanningEntityReferenceBadge(entity, related = true) { onOpen(entity.ref) }
        return
    }

    var expanded by remember { mutableStateOf(false) }
    Box {
        UnifiedMetaChip(text = "Пов’язано · ${related.size}", icon = Icons.Outlined.Link, onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            related.forEach { entity ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${entity.title} · ${entity.ref.entityClass.displayLabel()}",
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpen(entity.ref)
                    },
                )
            }
        }
    }
}
