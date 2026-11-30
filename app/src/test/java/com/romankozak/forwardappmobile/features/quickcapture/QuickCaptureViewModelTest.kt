package com.romankozak.forwardappmobile.features.quickcapture

import androidx.lifecycle.SavedStateHandle
import com.romankozak.forwardappmobile.core.context.SystemContexts
import com.romankozak.forwardappmobile.data.repository.InboxRepository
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

    @Test fun draftRestoresAndFailedCaptureRetainsIt() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        QuickCaptureViewModel(inbox, saved).edit("Remember this #idea")
        val restored = QuickCaptureViewModel(inbox, SavedStateHandle(mapOf("quickCaptureText" to saved.get<String>("quickCaptureText"))))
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
        val vm = QuickCaptureViewModel(inbox, SavedStateHandle())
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
