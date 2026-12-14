package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.sync.SnapshotBundle
import com.romankozak.forwardappmobile.core.data.models.sync.withoutEmbeddedWorkspaceTopology
import com.romankozak.forwardappmobile.core.sync.hasCaptureTable
import com.romankozak.forwardappmobile.database.AppDatabase

internal suspend fun AppDatabase.mergeCanonicalOrientationPayload(bundle: SnapshotBundle) {
    orientationDao().storeCanonicalPayload(
        bundle.copy(workspaces = bundle.workspaces?.map { it.withoutEmbeddedWorkspaceTopology() }),
        merge = true,
        workspaceDao = workspaceDao(),
        validateEmbeddedWorkspaceTopology = false,
        retireConvertedAspect = { retireConvertedAspect(it) },
    )
}

// Both the conversion command and accepted import replace the subtype and
// validate the immutable fact in this same transaction. Only this one DELETE
// may bypass the removal fence. The journal still requires full delivery.
internal suspend fun AppDatabase.retireConvertedAspect(id: String) {
    val sql = openHelper.writableDatabase
    check(sql.inTransaction())
    val dao = orientationDao()
    if (!sql.hasCaptureTable("capture_aspect_conversion")) {
        dao.retireAspectSubtypeForConversion(id)
        return
    }
    val key = arrayOf<Any?>(id)
    sql.execSQL("INSERT INTO capture_aspect_conversion(subjectId) VALUES(?)", key)
    try {
        dao.retireAspectSubtypeForConversion(id)
    } finally {
        sql.execSQL("DELETE FROM capture_aspect_conversion WHERE subjectId=?", key)
    }
}
