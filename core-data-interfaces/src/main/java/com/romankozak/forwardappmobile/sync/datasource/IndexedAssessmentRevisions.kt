package com.romankozak.forwardappmobile.sync.datasource

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity

/** Wire-order rows with explicit lookup semantics for current and historical references. */
interface IndexedAssessmentRevisions : List<OrientationAssessmentRevisionEntity> {
    fun lastRevision(id: String): OrientationAssessmentRevisionEntity?
    fun uniqueRevision(id: String): OrientationAssessmentRevisionEntity?
}
