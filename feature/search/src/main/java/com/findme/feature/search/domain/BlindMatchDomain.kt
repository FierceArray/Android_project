package com.findme.feature.search.domain

import com.findme.core.model.DealStage
import com.findme.core.model.IconCategory
import com.findme.core.model.ItemType
import com.findme.core.model.LostItem
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class BlindMatchCandidate(
    val lostItem: LostItem,
    val foundItem: LostItem,
    val confidencePercent: Int
)

interface BlindMatchCatalogReader {
    fun observeCatalogItems(): Flow<List<LostItem>>
}

class ObserveBlindMatchesUseCase @Inject constructor(
    private val reader: BlindMatchCatalogReader
) {
    operator fun invoke(activeRoleIsLost: Boolean): Flow<List<BlindMatchCandidate>> =
        reader.observeCatalogItems().map { items ->
            val activeItems = items.filter { it.dealStage != DealStage.ARCHIVED_374FZ }
            val lostList = activeItems.filter { it.type == ItemType.LOST }
            val foundList = activeItems.filter { it.type == ItemType.FOUND }
            val results = mutableListOf<BlindMatchCandidate>()

            for (lost in lostList) {
                for (found in foundList) {
                    if (lost.iconType == found.iconType) {
                        val sameArea = found.location.contains(lost.location.take(6), ignoreCase = true) ||
                                lost.location.contains(found.location.take(6), ignoreCase = true)
                        val confidence = when {
                            sameArea && lost.isVerified && found.isVerified -> 95
                            sameArea -> 85
                            lost.iconType == IconCategory.ELECTRONICS -> 72
                            else -> 0
                        }
                        if (confidence > 0) {
                            val relevantToUser = if (activeRoleIsLost) {
                                lost.isMine || !found.isMine
                            } else {
                                found.isMine || !lost.isMine
                            }
                            if (relevantToUser) {
                                results.add(
                                    BlindMatchCandidate(
                                        lostItem = lost,
                                        foundItem = found,
                                        confidencePercent = confidence
                                    )
                                )
                            }
                        }
                    }
                }
            }
            results.sortedByDescending { it.confidencePercent }
        }
}