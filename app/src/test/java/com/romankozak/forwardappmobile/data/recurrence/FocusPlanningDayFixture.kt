package com.romankozak.forwardappmobile.data.recurrence

import com.romankozak.forwardappmobile.data.dao.DayPlanDao
import com.romankozak.forwardappmobile.data.planning.day.DayPlanningScopeExtensionDao
import com.romankozak.forwardappmobile.data.planning.day.PersonalPlanningDay
import com.romankozak.forwardappmobile.data.planning.day.initialRows
import com.romankozak.forwardappmobile.data.planning.day.toEntity
import com.romankozak.forwardappmobile.database.AppDatabase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId

internal fun AppDatabase.stubFocusPlanningDay(): PersonalPlanningDay {
    val day = PersonalPlanningDay(LocalDate.parse("2026-04-25"), ZoneId.of("Europe/Kyiv"))
    val rows = day.initialRows(null, day.start)
    val plans = mockk<DayPlanDao>()
    val extensions = mockk<DayPlanningScopeExtensionDao>()
    every { dayPlanDao() } returns plans
    every { dayPlanningScopeExtensionDao() } returns extensions
    coEvery { plans.getPlanById(day.scopeId) } returns rows.plan
    coEvery { extensions.get(day.scopeId) } returns rows.extension.toEntity()
    return day
}
