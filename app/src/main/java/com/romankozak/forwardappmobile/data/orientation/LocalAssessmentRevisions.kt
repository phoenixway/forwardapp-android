package com.romankozak.forwardappmobile.data.orientation

import com.romankozak.forwardappmobile.core.data.models.entities.orientation.OrientationAssessmentRevisionEntity
import com.romankozak.forwardappmobile.sync.datasource.IndexedAssessmentRevisions

/** Used only inside the closure validator's Room transaction. */
internal class LocalAssessmentList<T : Any>(
    override val size: Int,
    private val at: (Int) -> T?,
    private val after: (String) -> T?,
    private val key: (T) -> String,
) : AbstractList<T>() {
    override fun get(index: Int): T {
        if (index !in indices) throw IndexOutOfBoundsException()
        return requireNotNull(at(index))
    }

    override fun iterator(): Iterator<T> = sequence {
        var row = at(0)
        while (row != null) {
            yield(row)
            row = after(key(row))
        }
    }.iterator()
}

internal class LocalAssessmentRevisions(private val dao: OrientationDao) :
    List<OrientationAssessmentRevisionEntity> by LocalAssessmentList(
        dao.assessmentRevisionCount(), dao::assessmentRevisionAt, dao::assessmentRevisionAfter, { it.id },
    ),
    IndexedAssessmentRevisions {
    override fun lastRevision(id: String) = dao.assessmentRevisionRow(id)
    override fun uniqueRevision(id: String) = dao.assessmentRevisionRow(id)
}
