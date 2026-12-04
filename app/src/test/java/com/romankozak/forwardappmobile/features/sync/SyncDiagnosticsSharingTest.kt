package com.romankozak.forwardappmobile.features.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncDiagnosticsSharingTest {
    @Test fun `share grants read access to a JSON file preserving remote source`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dump = SyncDiagnosticsDump(123, "remote-version", "15", "Remote phone", emptyList())

        val intent = prepareSyncDiagnosticsShare(context, dump)

        assertThat(intent.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(intent.type).isEqualTo("application/json")
        assertThat(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertThat(uri.scheme).isEqualTo("content")
        assertThat(intent.clipData?.getItemAt(0)?.uri).isEqualTo(uri)
        val json = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        assertThat(decodeSyncDiagnostics(json)).isEqualTo(dump)
    }
}
