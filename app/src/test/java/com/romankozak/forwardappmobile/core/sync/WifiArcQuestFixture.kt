package com.romankozak.forwardappmobile.core.sync

import com.romankozak.forwardappmobile.core.data.models.entities.ArcQuestEntity
import com.romankozak.forwardappmobile.data.daythemes.CanonicalDayThemeBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationBootstrapper
import com.romankozak.forwardappmobile.data.orientation.CanonicalOrientationRepository
import com.romankozak.forwardappmobile.data.orientation.QuestOrientationBridge
import com.romankozak.forwardappmobile.data.planning.CanonicalPlanningRepository
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAdapter
import com.romankozak.forwardappmobile.data.planning.strategic.CanonicalStrategicPlanningAuthorityActivator
import com.romankozak.forwardappmobile.database.AppDatabase
import io.mockk.mockk

abstract class WifiArcQuestFixture : WifiDayCheckpointFixture() {
    internal class Strategic(db: AppDatabase) {
        private val themes = CanonicalDayThemeBootstrapper(db, db.dayThemeDocumentDao(), db.canonicalDayThemeDao())
        private val bootstrap = CanonicalOrientationBootstrapper(db, db.orientationDao(), db.goalDao(),
            db.mainBeaconDao(), db.arcQuestDao(), db.canonicalDayThemeDao(), themes)
        private val bridge = QuestOrientationBridge(db.orientationDao(), bootstrap)
        val authority = CanonicalStrategicPlanningAuthorityActivator(db, bridge, mockk(relaxed = true))
        val orientations = CanonicalOrientationRepository(db, db.orientationDao())
        val adapter = CanonicalStrategicPlanningAdapter(db, authority,
            CanonicalPlanningRepository(db, db.planningDao(), db.dayPlanningScopeExtensionDao(),
                db.tacticalPlanningScopeExtensionDao()), orientations, bridge)
    }

    override fun configurePlanningMerge(db: AppDatabase, stores: MutableMap<Class<*>, Any>) {
        val strategic = Strategic(db)
        stores[CanonicalStrategicPlanningAuthorityActivator::class.java] = strategic.authority
        stores[CanonicalStrategicPlanningAdapter::class.java] = strategic.adapter
    }

    internal suspend fun WifiTestNode.seedArcQuest(row: ArcQuestEntity): ArcQuestEntity {
        val strategic = Strategic(db)
        strategic.authority.admitCanonicalIngress()
        strategic.adapter.addQuest(row)
        return requireNotNull(db.arcQuestDao().getById(row.id))
    }
}
