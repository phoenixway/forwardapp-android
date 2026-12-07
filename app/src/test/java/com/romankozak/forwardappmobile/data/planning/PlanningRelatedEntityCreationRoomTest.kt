package com.romankozak.forwardappmobile.data.planning

import com.google.common.truth.Truth.assertThat
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayPlan
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayTask
import com.romankozak.forwardappmobile.core.data.models.entities.planning.*
import com.romankozak.forwardappmobile.data.orientation.SemanticDeletionRoomFixture
import com.romankozak.forwardappmobile.data.workspace.workspaceDeletionRepository
import com.romankozak.forwardappmobile.features.entitybrowser.CanonicalEntityClass
import com.romankozak.forwardappmobile.shared.core.models.orientation.OrientationKind
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlanningRelatedEntityCreationRoomTest {
    private val owner = PlanningReferenceOwner(PlanningReferenceOwnerKind.DAY_TASK, "task")
    private fun repository(f: SemanticDeletionRoomFixture) = PlanningRelatedEntityCreationRepository(
        f.db, f.orientations, f.aspects, workspaceDeletionRepository(f.db), CanonicalPlanningReferenceRepository(f.db),
    )
    private suspend fun seed(f: SemanticDeletionRoomFixture) {
        f.db.dayPlanDao().insertAll(listOf(DayPlan(id = "day", date = 1)))
        f.db.dayTaskDao().insert(DayTask(id = owner.id, dayPlanId = "day", title = "Task"))
    }

    @Test fun `new orientation and aspect attach exact identity as RELATED without participation`() = runBlocking<Unit> {
        SemanticDeletionRoomFixture().use { f ->
            seed(f)
            val repo = repository(f)
            val before = f.rows()
            val orientation = repo.createAndAttach(owner, CanonicalEntityClass.ORIENTATION, "  New meaning  ", OrientationKind.INTENT)
            val aspect = repo.createAndAttach(owner, CanonicalEntityClass.ASPECT, "New aspect", null)
            val rows = f.db.planningReferenceDao().getForOwner(owner.kind.name, owner.id)
            assertThat(rows.map { it.targetId }).containsExactly(orientation, aspect)
            assertThat(rows.map { it.targetKind }).containsExactly("ORIENTATION", "ASPECT")
            assertThat(rows.all { it.role == "RELATED" && !it.isDeleted }).isTrue()
            assertThat(f.dao.getManagedSubject(orientation)!!.title).isEqualTo("New meaning")
            assertThat(f.rows()["planning_commitments"]).isEqualTo(before["planning_commitments"])
            assertThat(f.rows()["hierarchy_placements"]).isEqualTo(before["hierarchy_placements"])
        }
    }

    @Test fun `late reference failure rolls back newly created semantic identity`() = runBlocking<Unit> {
        SemanticDeletionRoomFixture().use { f ->
            seed(f)
            f.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_new_related BEFORE INSERT ON planning_references BEGIN SELECT RAISE(ABORT, 'reference rejected'); END")
            val before = f.rows()
            val result = runCatching { repository(f).createAndAttach(owner, CanonicalEntityClass.ORIENTATION, "New", OrientationKind.INTENT) }
            assertThat(result.isFailure).isTrue()
            assertThat(f.rows()).isEqualTo(before)
        }
    }

    @Test fun `Workspace uses normal canonical creation and late attach failure rolls back placement too`() = runBlocking<Unit> {
        SemanticDeletionRoomFixture().use { f ->
            seed(f)
            val repo = repository(f)
            val id = repo.createAndAttach(owner, CanonicalEntityClass.WORKSPACE, "Operations", null)
            assertThat(f.db.workspaceDao().getById(id)!!.nameOverride).isEqualTo("Operations")
            assertThat(f.db.planningReferenceDao().getAll().single().targetId).isEqualTo(id)
            assertThat(f.db.planningReferenceDao().getAll().single().targetKind).isEqualTo("WORKSPACE")
            f.db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_new_related BEFORE INSERT ON planning_references BEGIN SELECT RAISE(ABORT, 'reference rejected'); END")
            val before = f.rows()
            assertThat(runCatching { repo.createAndAttach(owner, CanonicalEntityClass.WORKSPACE, "Rollback", null) }.isFailure).isTrue()
            assertThat(f.rows()).isEqualTo(before)
        }
    }

    @Test fun `missing owner blank title and unsupported kind create nothing`() = runBlocking<Unit> {
        SemanticDeletionRoomFixture().use { f ->
            val repo = repository(f)
            val before = f.rows()
            assertThat(runCatching { repo.createAndAttach(owner, CanonicalEntityClass.ASPECT, "New", null) }.isFailure).isTrue()
            assertThat(f.rows()).isEqualTo(before)
            seed(f)
            val seeded = f.rows()
            assertThat(runCatching { repo.createAndAttach(owner, CanonicalEntityClass.ASPECT, "  ", null) }.isFailure).isTrue()
            assertThat(runCatching { repo.createAndAttach(owner, CanonicalEntityClass.ORIENTATION, "New", null) }.isFailure).isTrue()
            assertThat(f.rows()).isEqualTo(seeded)
        }
    }
}
