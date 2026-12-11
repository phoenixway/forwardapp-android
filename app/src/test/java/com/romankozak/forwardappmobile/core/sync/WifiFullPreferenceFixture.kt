package com.romankozak.forwardappmobile.core.sync

import android.content.Context
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.romankozak.forwardappmobile.sync.MergeRepository
import com.romankozak.forwardappmobile.sync.SyncFileService
import com.romankozak.forwardappmobile.sync.datasource.FullBackupLocalDataSource
import io.mockk.mockk
import java.io.File

/** Full Android envelope for this family, read independently of the incremental journal. */
internal suspend fun fullPreferenceTransfer(sender: WifiTestNode, receiver: WifiTestNode) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val file = File.createTempFile("full-preferences-", ".json", context.cacheDir)
    try {
        sender.db.withTransaction {
            writePreferenceBackup(
                file, sender.db.workspaceDao().getAll(),
                sender.db.workspacePresentationPreferencesDao().getAll().map { it.toTransportSnapshot() },
            )
        }
        // Empty assessment arrays in the canonical envelope select the usual indexed importer.
        val backup = mockk<FullBackupLocalDataSource>(relaxed = true)
        val merge = MergeRepository(createRoomMergeSubject(receiver.db), backup, mockk())
        val service = SyncFileService(mockk(), backup, merge, mockk(), mockk(), context)
        service.importWifiBackupFile(file, requireEnvelope = true).getOrThrow()
    } finally {
        file.delete()
    }
}
