package com.romankozak.forwardappmobile.data.repository

import com.romankozak.forwardappmobile.core.data.models.entities.RelatedLink
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusItem
import com.romankozak.forwardappmobile.core.data.models.entities.day_management.DayFocusType
import androidx.room.withTransaction
import com.romankozak.forwardappmobile.data.recurrence.capturePriorityCreation
import com.romankozak.forwardappmobile.database.AppDatabase
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DayFocusesRepository
    @Inject
    constructor(
        private val db: AppDatabase,
    ) {
        private val dayFocusItemDao = db.dayFocusItemDao()

        fun getItemsForDayPlan(dayPlanId: String): Flow<List<DayFocusItem>> = dayFocusItemDao.getItemsForDayPlan(dayPlanId)

        suspend fun nextOrderForDayPlan(dayPlanId: String): Long =
            dayFocusItemDao.getItemsForDayPlanSync(dayPlanId)
                .filterNot { it.isDeleted }
                .size
                .toLong()

        suspend fun addItem(
            dayPlanId: String,
            title: String,
            notes: String?,
            relatedLinks: List<RelatedLink>,
            type: DayFocusType,
            order: Long,
            budgetPercent: Int?,
        ): DayFocusItem {
            val now = System.currentTimeMillis()
            val item =
                DayFocusItem(
                    dayPlanId = dayPlanId,
                    title = title,
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    relatedLinks = relatedLinks,
                    type = type,
                    isEveryday = false,
                    recurringKey = null,
                    budgetPercent = budgetPercent,
                    order = order,
                    createdAt = now,
                    updatedAt = now,
                    syncedAt = null,
                    version = 1,
                )
            return db.withTransaction {
                db.capturePriorityCreation {
                    dayFocusItemDao.insert(item)
                    item
                }
            }
        }

        suspend fun updateItem(
            item: DayFocusItem,
            title: String,
            notes: String?,
            relatedLinks: List<RelatedLink>,
            type: DayFocusType,
            budgetPercent: Int?,
        ): DayFocusItem {
            val now = System.currentTimeMillis()
            val updatedItem =
                item.copy(
                    title = title,
                    notes = notes?.trim()?.takeIf { it.isNotEmpty() },
                    relatedLinks = relatedLinks,
                    type = type,
                    budgetPercent = budgetPercent,
                    updatedAt = now,
                    syncedAt = null,
                    version = item.version + 1,
                )
            dayFocusItemDao.update(updatedItem)
            return updatedItem
        }

        suspend fun deleteItem(itemId: String) {
            dayFocusItemDao.softDelete(itemId = itemId, updatedAt = System.currentTimeMillis())
        }

        suspend fun removeRelatedLink(itemId: String, link: RelatedLink): DayFocusItem =
            dayFocusItemDao.removeRelatedLink(itemId, link, System.currentTimeMillis())

        suspend fun deleteItemEverywhere(item: DayFocusItem) {
            val seriesId =
                requireNotNull(item.recurrenceSeriesId) {
                    "Cannot delete recurring focus series for non-canonical item ${item.id}"
                }
            dayFocusItemDao.softDeleteCanonicalRecurrenceSeries(
                seriesId = seriesId,
                updatedAt = System.currentTimeMillis(),
            )
        }

        suspend fun reorderItems(items: List<DayFocusItem>) = db.withTransaction {
            val now = System.currentTimeMillis()
            items.forEachIndexed { index, item ->
                dayFocusItemDao.updateOrder(
                    itemId = item.id,
                    order = index.toLong(),
                    updatedAt = now,
                )
            }
        }
    }
