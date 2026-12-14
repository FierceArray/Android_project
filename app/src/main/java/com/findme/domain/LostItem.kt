package com.findme

typealias ItemType = com.findme.core.model.ItemType
typealias IconCategory = com.findme.core.model.IconCategory
typealias SortOrder = com.findme.core.model.SortOrder
typealias PhotoAttachment = com.findme.core.model.PhotoAttachment
typealias AvatarPreset = com.findme.core.model.AvatarPreset
typealias SyncStatus = com.findme.core.model.SyncStatus
typealias DealStage = com.findme.core.model.DealStage
typealias LostItem = com.findme.core.model.LostItem

fun formatMillisToUserTime(millis: Long): String =
    com.findme.core.model.formatMillisToUserTime(millis)