package com.romankozak.forwardappmobile.features.sync

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.sync.receiveWifiSnapshot
import com.romankozak.forwardappmobile.sync.withWifiSnapshotSpool
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WifiSnapshotSpoolTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun `multi-buffer transfer writes exact bytes and deletes the owned file`() = runBlocking {
        val data = ByteArray(192_001) { it.toByte() }
        withWifiSnapshotSpool(temporary.root) { file ->
            assertThat(ByteReadChannel(data).receiveWifiSnapshot(file, data.size.toLong())).isEqualTo(data.size.toLong())
            assertThat(file.readBytes()).isEqualTo(data)
        }
        assertThat(temporary.root.listFiles().orEmpty().toList()).isEmpty()
    }

    @Test fun `truncated oversized and cancelled transfers leave no owned files`() = runBlocking {
        val data = byteArrayOf(1, 2, 3)
        val truncated = runCatching {
            withWifiSnapshotSpool(temporary.root) { file ->
                ByteReadChannel(data).receiveWifiSnapshot(file, 4)
            }
        }
        assertThat(truncated.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)

        val oversized = runCatching {
            withWifiSnapshotSpool(temporary.root) { file ->
                ByteReadChannel(data).receiveWifiSnapshot(file, 128L * 1024 * 1024 + 1)
            }
        }
        assertThat(oversized.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)

        val cancelled = runCatching {
            withWifiSnapshotSpool(temporary.root) { file ->
                file.writeBytes(data)
                throw CancellationException("Stopped")
            }
        }
        assertThat(cancelled.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
        assertThat(temporary.root.listFiles().orEmpty().toList()).isEmpty()
    }
}
