package com.romankozak.forwardappmobile.features.daymanagement.ui.dayplan.tasklist

import androidx.lifecycle.ViewModelStore
import com.romankozak.forwardappmobile.core.data.models.entities.orientation.WorkspaceBindingEntity
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.core.navigation.*
import com.romankozak.forwardappmobile.data.entitybrowser.CanonicalEntityCatalogRepository
import com.romankozak.forwardappmobile.data.orientation.OrientationDao
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningReferenceRepository
import com.romankozak.forwardappmobile.features.entitybrowser.*
import com.romankozak.forwardappmobile.features.planning.projectPlanningReferenceSources
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DayTaskReferenceBadgesTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val orientation = CanonicalEntitySummary(CanonicalEntityRef.Orientation("source"), "Health")
    private val workspace = CanonicalEntitySummary(CanonicalEntityRef.Workspace("work"), "Operational")
    private val aspect = CanonicalEntitySummary(CanonicalEntityRef.Aspect("work"), "Planning")
    private fun row() = PlanningReferenceEntity("reference", "DAY_TASK", "exact-task", "ORIENTATION", "source", "SOURCE", 1, 1, null, 1, false)
    private fun binding(kind: String = "EMBODIES") = WorkspaceBindingEntity("binding", "work", "source", kind, true, 0, 1, 1, null, false, 1)
    private val rows = MutableStateFlow(listOf(row()))
    private val catalog = MutableStateFlow(listOf(orientation, workspace))
    private val bindings = MutableStateFlow(emptyList<WorkspaceBindingEntity>())
    private val references = mockk<CanonicalPlanningReferenceRepository> { every { observeAll() } returns rows }
    private val entities = mockk<CanonicalEntityCatalogRepository> { every { observeCatalog() } returns catalog }
    private val dao = mockk<OrientationDao> { every { observeWorkspaceBindings() } returns bindings }
    private val navigation = mockk<DefaultNavigationDispatcher>(relaxed = true)
    private val store = ViewModelStore()
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { store.clear(); Dispatchers.resetMain() }
    private fun model() = DayTaskReferenceBadgesViewModel(references, entities, dao, navigation, dispatcher).also { store.put("model", it) }

    @Test fun `workspace and aspect SOURCE badges resolve exact typed targets`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        catalog.value = listOf(orientation, workspace, aspect)
        rows.value = listOf(row().copy(targetKind = "WORKSPACE", targetId = "work"))
        assertEquals(workspace, model.snapshot.value.sources.getValue("exact-task"))
        model.open(workspace.ref)
        model.open(aspect.ref)
        verify(exactly = 1) { navigation.navigate(any<NavTarget>()) }
        verify { navigation.navigate(NavTarget.Workspace("work")) }

        rows.value = listOf(row().copy(targetKind = "ASPECT", targetId = "work"))
        assertEquals(aspect, model.snapshot.value.sources.getValue("exact-task"))
        model.open(aspect.ref)
        verify(exactly = 1) { navigation.navigate(NavTarget.SemanticEntityEditor("work")) }
    }

    @Test fun `RELATED badges use live typed references for the exact task`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        catalog.value = listOf(orientation, workspace, aspect)
        val related = row().copy(role = "RELATED")
        val workspaceLink = related.copy(id = "workspace", targetKind = "WORKSPACE", targetId = "work")
        val aspectLink = related.copy(id = "aspect", targetKind = "ASPECT", targetId = "work")
        rows.value = listOf(related, workspaceLink, aspectLink,
            related.copy(id = "malformed", targetId = " "),
            aspectLink.copy(id = "mission", ownerKind = "TACTICAL_MISSION"),
            workspaceLink.copy(id = "other", ownerId = "another-task", isDeleted = true))
        assertEquals(mapOf("exact-task" to listOf(orientation, workspace, aspect)), model.snapshot.value.related)
        assertTrue(model.snapshot.value.sources.isEmpty())
        rows.value = listOf(related, workspaceLink, aspectLink.copy(isDeleted = true))
        assertEquals(listOf(orientation, workspace), model.snapshot.value.related.getValue("exact-task"))
    }

    @Test fun `Properties RELATED badges react to edits deletion and exact EMBODIES navigation`() = runTest {
        rows.value = listOf(row().copy(role = "RELATED"))
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        assertEquals(listOf(orientation), model.snapshot.value.related.getValue("exact-task"))
        bindings.value = listOf(binding()); model.open(orientation.ref)
        verify(exactly = 1) { navigation.navigate(NavTarget.Workspace("work")) }
        catalog.value = listOf(orientation.copy(title = "Renamed"), workspace)
        assertEquals("Renamed", model.snapshot.value.related.getValue("exact-task").single().title)
        bindings.value = emptyList(); model.open(orientation.ref)
        verify(exactly = 1) { navigation.navigate(NavTarget.SemanticEntityEditor("source")) }
        catalog.value = listOf(workspace); assertTrue(model.snapshot.value.related.isEmpty()); model.open(orientation.ref)
        verify(exactly = 2) { navigation.navigate(any<NavTarget>()) }
        verify(exactly = 1) { references.observeAll() }
    }

    @Test fun `exact DAY_TASK SOURCE shows canonical Orientation title`() {
        assertEquals(mapOf("exact-task" to orientation), projectPlanningReferenceSources(rows.value, catalog.value, PlanningReferenceOwnerKind.DAY_TASK))
    }

    @Test fun `RELATED other owners targets and missing subjects do not infer an Orientation source`() {
        val ignored = listOf(row().copy(role = "RELATED"), row().copy(ownerKind = "TACTICAL_MISSION"),
            row().copy(targetKind = "WORKSPACE"), row().copy(targetKind = "ASPECT"), row().copy(isDeleted = true), row().copy(ownerId = ""))
        ignored.forEach { assertTrue(projectPlanningReferenceSources(listOf(it), catalog.value, PlanningReferenceOwnerKind.DAY_TASK).isEmpty()) }
        assertTrue(projectPlanningReferenceSources(rows.value, listOf(workspace.copy(ref = CanonicalEntityRef.Workspace("source"))), PlanningReferenceOwnerKind.DAY_TASK).isEmpty())
    }

    @Test fun `ambiguous SOURCE fails closed even across typed targets`() {
        val duplicate = row().copy(id = "second", targetKind = "WORKSPACE")
        assertTrue(projectPlanningReferenceSources(listOf(row(), duplicate), catalog.value, PlanningReferenceOwnerKind.DAY_TASK).isEmpty())
    }

    @Test fun `normal source opens exact semantic editor`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        model.open(orientation.ref)
        verify(exactly = 1) { navigation.navigate(NavTarget.SemanticEntityEditor("source")) }
        model.open(CanonicalEntityRef.Orientation("unknown"))
        verify(exactly = 1) { navigation.navigate(any<NavTarget>()) }
    }

    @Test fun `binding changes and Workspace deletion update primary navigation reactively`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        bindings.value = listOf(binding()); model.open(orientation.ref)
        bindings.value = emptyList(); model.open(orientation.ref)
        bindings.value = listOf(binding()); catalog.value = listOf(orientation); model.open(orientation.ref)
        verify(exactly = 1) { navigation.navigate(NavTarget.Workspace("work")) }
        verify(exactly = 2) { navigation.navigate(NavTarget.SemanticEntityEditor("source")) }
    }

    @Test fun `non EMBODIES deleted and ambiguous bindings never redirect`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        listOf("REALIZES", "SUPPORTS", "MONITORS").forEach { bindings.value = listOf(binding(it)); model.open(orientation.ref) }
        bindings.value = listOf(binding().copy(isDeleted = true)); model.open(orientation.ref)
        bindings.value = listOf(binding(), binding().copy(id = "second")); model.open(orientation.ref)
        verify(exactly = 5) { navigation.navigate(NavTarget.SemanticEntityEditor("source")) }
        verify(exactly = 0) { navigation.navigate(match<NavTarget> { it is NavTarget.Workspace }) }
    }

    @Test fun `rename reference removal and source deletion update badges from bulk snapshots`() = runTest {
        val model = model()
        backgroundScope.launch(dispatcher) { model.snapshot.collect {} }
        catalog.value = listOf(orientation.copy(title = "Renamed"), workspace)
        assertEquals("Renamed", model.snapshot.value.sources.getValue("exact-task").title)
        rows.value = emptyList(); assertTrue(model.snapshot.value.sources.isEmpty())
        rows.value = listOf(row()); assertEquals(1, model.snapshot.value.sources.size)
        catalog.value = listOf(workspace); assertTrue(model.snapshot.value.sources.isEmpty())
        model.open(orientation.ref); verify(exactly = 0) { navigation.navigate(any<NavTarget>()) }
        verify(exactly = 1) { references.observeAll() }
        verify(exactly = 1) { entities.observeCatalog() }
        verify(exactly = 1) { dao.observeWorkspaceBindings() }
    }
}
