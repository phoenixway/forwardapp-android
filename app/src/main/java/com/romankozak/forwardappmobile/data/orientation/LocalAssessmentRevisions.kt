package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.sync.datasource.IndexedAssessmentRevisions

/** Used only inside the closure validator's Room transaction. */
internal fun <T : Any> localAssessmentList(keys: List<String>, load: (String) -> T?): List<T> =
    object : AbstractList<T>() {
        override val size = keys.size
        override fun get(index: Int): T = requireNotNull(load(keys[index]))
    }

internal class LocalAssessmentRevisions(private val dao: OrientationDao) :
    List<OrientationAssessmentRevisionEntity> by localAssessmentList(dao.assessmentRevisionKeys(), dao::assessmentRevisionRow),
    IndexedAssessmentRevisions {
    override fun lastRevision(id: String) = dao.assessmentRevisionRow(id)
    override fun uniqueRevision(id: String) = dao.assessmentRevisionRow(id)
}
