package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.sync.COMPOSITION_PLANNING_FORMAT_VERSION
import com.romankozak.forwardappmobile.core.data.models.sync.CURRENT_PLANNING_FORMAT_VERSION
import com.romankozak.forwardappmobile.data.planning.day.CanonicalDayPlanningAuthorityActivator
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAuthorityActivator
import com.romankozak.forwardappmobile.data.planning.tactical.CanonicalTacticalPlanningAuthorityActivator
import com.romankozak.forwardappmobile.sync.datasource.SnapshotMergeOperation
import com.romankozak.forwardappmobile.sync.datasource.measureSnapshotMergeOperation

internal suspend fun projectMergedPlanning(
    formatVersion: Int?,
    day: CanonicalDayPlanningAuthorityActivator,
    tactical: CanonicalTacticalPlanningAuthorityActivator,
    strategic: CanonicalStrategicPlanningAuthorityActivator,
    strategicAdapter: CanonicalStrategicPlanningAdapter?,
) {
    measureSnapshotMergeOperation(SnapshotMergeOperation.DAY_PLANNING_PROJECTION) {
        day.ensureActivated()
        if (formatVersion == null) day.ingestLegacyCompatibilityProjection()
        day.projectCompatibilityRows()
    }
    measureSnapshotMergeOperation(SnapshotMergeOperation.TACTICAL_PLANNING_PROJECTION) {
        if (formatVersion == null) tactical.ensureActivated() else tactical.admitCanonicalIngress()
        tactical.projectCompatibilityRows()
    }
    measureSnapshotMergeOperation(SnapshotMergeOperation.STRATEGIC_PLANNING_PROJECTION) {
        if (formatVersion == CURRENT_PLANNING_FORMAT_VERSION || formatVersion == COMPOSITION_PLANNING_FORMAT_VERSION) {
            strategic.admitCanonicalIngress()
        } else {
            strategic.ensureActivated()
        }
        strategicAdapter?.projectCompatibilityRows()
    }
}
