package com.romankozak.forwardappmobile.sync.datasource

import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayFocusItemSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayPlanSnapshot
import com.romankozak.forwardappmobile.core.data.models.sync.snapshots.day_management.DayTaskSnapshot
import kotlinx.coroutines.flow.Flow

/** Cold row sources scoped to the enclosing full Wi-Fi snapshot read. */
data class WifiDaySnapshotRows(
    val plans: Flow<DayPlanSnapshot>,
    val focusItems: Flow<DayFocusItemSnapshot>,
    val tasks: Flow<DayTaskSnapshot>,
)
