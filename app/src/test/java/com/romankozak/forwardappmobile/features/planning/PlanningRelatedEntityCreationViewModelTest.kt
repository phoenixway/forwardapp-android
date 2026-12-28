package com.romankozak.forwardappmobile.features.planning

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.planning.PlanningRelatedEntityCreationRepository
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityClass
import io.mockk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlanningRelatedEntityCreationViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = mockk<PlanningRelatedEntityCreationRepository>()
    private val owner = PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, "task")
    private val store = ViewModelStore()
    @Before fun before() { Dispatchers.setMain(dispatcher) }
    @After fun after() { store.clear(); Dispatchers.resetMain() }
    private fun model() = PlanningRelatedEntityCreationViewModel(repository, androidx.lifecycle.SavedStateHandle()).also { store.put("create", it) }

    @Test fun `double submit is guarded and close waits for successful attachment`() = runTest {
        val gate = CompletableDeferred<String>()
        coEvery { repository.createAndAttach(owner, CanonicalEntityClass.WORKSPACE, "Operations", null) } coAnswers { gate.await() }
        val model = model()
        model.entityClass(CanonicalEntityClass.WORKSPACE)
        model.name("Operations")
        var closed = 0
        model.create(owner) { closed++ }
        model.create(owner) { closed++ }
        model.name("Changed while saving")
        assertThat(model.state.value.busy).isTrue()
        assertThat(closed).isEqualTo(0)
        gate.complete("workspace")
        assertThat(model.state.value.busy).isFalse()
        assertThat(closed).isEqualTo(1)
        coVerify(exactly = 1) { repository.createAndAttach(any(), any(), any(), any()) }
    }

    @Test fun `failure preserves draft and retry uses same requested class`() = runTest {
        coEvery { repository.createAndAttach(any(), any(), any(), any()) } throws IllegalStateException("Unavailable task")
        val model = model()
        model.entityClass(CanonicalEntityClass.ASPECT)
        model.name("Health")
        model.create(owner) { error("Must stay open") }
        assertThat(model.state.value.error).isEqualTo("Unavailable task")
        assertThat(model.state.value.name).isEqualTo("Health")
        assertThat(model.state.value.entityClass).isEqualTo(CanonicalEntityClass.ASPECT)
        coEvery { repository.createAndAttach(owner, CanonicalEntityClass.ASPECT, "Health", null) } returns "aspect"
        var closed = false
        model.create(owner) { closed = true }
        assertThat(closed).isTrue()
    }
}
