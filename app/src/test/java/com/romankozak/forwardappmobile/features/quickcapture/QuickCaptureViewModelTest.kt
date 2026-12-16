package com.romankozak.forwardappmobile.features.quickcapture

import androidx.lifecycle.SavedStateHandle
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.data.repository.InboxRepository
import com.romankozak.forwardappmobile.core.data.models.entities.InboxRecord
import com.romankozak.forwardappmobile.data.orientation.CanonicalSemanticTagRepository
import com.romankozak.forwardappmobile.data.repository.TagCatalogRepository
import com.romankozak.forwardappmobile.shared.core.models.orientation.ManagedSubjectRef
import com.romankozak.forwardappmobile.shared.core.models.orientation.ManagedSubjectType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class QuickCaptureViewModelTest {
    private val inbox = mockk<InboxRepository>()
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun teardown() { Dispatchers.resetMain() }

    @Test fun pickerCombinesPreviousCapturesAndCatalogAndSemanticTags() = runTest(dispatcher) {
        val catalog = mockk<TagCatalogRepository>()
        val semantic = mockk<CanonicalSemanticTagRepository>()
        val owner = ManagedSubjectRef(ManagedSubjectType.ORIENTATION, "owner")
        every { catalog.tags } returns flowOf(listOf("#Project", "#WORK"))
        every { semantic.observeAllTags() } returns flowOf(mapOf(owner to setOf("work", "topic")))
        val record = InboxRecord("one", SystemContexts.INBOX.raw, "Entry #Work #idea", 1L, 0L)
        every { inbox.getInboxRecordsStream(SystemContexts.INBOX.raw) } returns flowOf(listOf(record))
        val vm = QuickCaptureViewModel(inbox, SavedStateHandle(), catalog, semantic)
        assertEquals(listOf("#idea", "#Project", "#topic", "#Work"), vm.tagCatalog.first())
    }

    @Test fun draftRestoresAndFailedCaptureRetainsIt() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        QuickCaptureViewModel(inbox, saved, mockk(), mockk()).edit("Remember this #idea")
        val restored = QuickCaptureViewModel(inbox, SavedStateHandle(mapOf("quickCaptureText" to saved.get<String>("quickCaptureText"))), mockk(), mockk())
        assertEquals("Remember this #idea", restored.text.value)
        coEvery { inbox.addInboxRecord(any(), any()) } throws IllegalStateException("offline")
        restored.capture()
        advanceUntilIdle()
        assertEquals("Remember this #idea", restored.text.value)
        assertFalse(restored.saving.value)
        assertNotNull(restored.message.value)
    }

    @Test fun successfulCaptureClearsOnlyAfterSavingAndIgnoresDoubleTap() = runTest(dispatcher) {
        coEvery { inbox.addInboxRecord(any(), any()) } returns "record"
        val vm = QuickCaptureViewModel(inbox, SavedStateHandle(), mockk(), mockk())
        vm.edit("A thought")
        vm.capture()
        vm.capture()
        assertEquals("A thought", vm.text.value)
        assertTrue(vm.saving.value)
        advanceUntilIdle()
        assertEquals("", vm.text.value)
        coVerify(exactly = 1) { inbox.addInboxRecord("A thought", SystemContexts.INBOX.raw) }
    }
}
