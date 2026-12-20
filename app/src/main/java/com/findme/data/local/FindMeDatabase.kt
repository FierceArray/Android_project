package com.findme

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class FindMeTypeConverters {
    @TypeConverter
    fun fromItemType(value: ItemType): String = value.name

    @TypeConverter
    fun toItemType(value: String): ItemType =
        runCatching { ItemType.valueOf(value) }.getOrDefault(ItemType.LOST)

    @TypeConverter
    fun fromIconCategory(value: IconCategory): String = value.name

    @TypeConverter
    fun toIconCategory(value: String): IconCategory =
        runCatching { IconCategory.valueOf(value) }.getOrDefault(IconCategory.OTHER)

    @TypeConverter
    fun fromPhotoAttachment(value: PhotoAttachment): String = value.name

    @TypeConverter
    fun toPhotoAttachment(value: String): PhotoAttachment =
        runCatching { PhotoAttachment.valueOf(value) }.getOrDefault(PhotoAttachment.NONE)

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.SYNCED)
}

@Entity(tableName = "lost_items")
data class LostItemEntity(
    @PrimaryKey val id: String,
    val type: ItemType,
    val category: String,
    val description: String,
    val location: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long? = null,
    val changeNote: String? = null,
    val ownerEmail: String,
    val isVerified: Boolean,
    val photoAttachment: PhotoAttachment,
    val iconType: IconCategory,
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val secretMarks: String? = null
)

@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["itemId"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val senderName: String,
    val senderEmail: String,
    val text: String,
    val timestampMillis: Long,
    val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Entity(tableName = "background_tasks")
data class BackgroundTaskEntity(
    @PrimaryKey val taskKey: String,
    val status: String,
    val progressPercent: Int,
    val matchedPairsCount: Int,
    val summaryText: String,
    val exportFileName: String? = null,
    val updatedAtMillis: Long
)

data class LostItemWithMessages(
    @Embedded val item: LostItemEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "itemId"
    )
    val messages: List<ChatMessageEntity>
)

fun LostItemEntity.toDomain(activeUserEmail: String): LostItem = LostItem(
    id = id,
    type = type,
    category = category,
    description = description,
    location = location,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    changeNote = changeNote,
    secretMarks = secretMarks,
    ownerEmail = ownerEmail,
    isMine = ownerEmail.equals(activeUserEmail, ignoreCase = true),
    isVerified = isVerified,
    syncStatus = syncStatus,
    photoAttachment = photoAttachment,
    iconType = iconType
)

fun LostItem.toEntity(): LostItemEntity = LostItemEntity(
    id = id,
    type = type,
    category = category,
    description = description,
    location = location,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    changeNote = changeNote,
    ownerEmail = ownerEmail,
    isVerified = isVerified,
    photoAttachment = photoAttachment,
    iconType = iconType,
    syncStatus = syncStatus,
    secretMarks = secretMarks
)

fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
    id = id,
    itemId = itemId,
    senderName = senderName,
    senderEmail = senderEmail,
    text = text,
    timestampMillis = timestampMillis,
    isDelivered = syncStatus == SyncStatus.SYNCED,
    syncStatus = syncStatus
)

fun ChatMessage.toEntity(): ChatMessageEntity = ChatMessageEntity(
    id = id,
    itemId = itemId,
    senderName = senderName,
    senderEmail = senderEmail,
    text = text,
    timestampMillis = timestampMillis,
    syncStatus = syncStatus
)

@Dao
interface LostItemDao {
    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items ORDER BY createdAtMillis DESC"
    )
    fun observeAllItems(): Flow<List<LostItemEntity>>

    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items ORDER BY createdAtMillis DESC"
    )
    suspend fun getAllItemsSnapshot(): List<LostItemEntity>

    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items ORDER BY createdAtMillis DESC"
    )
    fun observeItemsWithMessages(): Flow<List<LostItemWithMessages>>

    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items WHERE id = :itemId LIMIT 1"
    )
    fun observeItemWithMessagesById(itemId: String): Flow<LostItemWithMessages?>

    @Query(
        "SELECT id, itemId, senderName, senderEmail, text, timestampMillis, syncStatus " +
                "FROM chat_messages ORDER BY timestampMillis ASC"
    )
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>

    @Query(
        "SELECT id, itemId, senderName, senderEmail, text, timestampMillis, syncStatus " +
                "FROM chat_messages ORDER BY timestampMillis ASC"
    )
    suspend fun getAllMessagesSnapshot(): List<ChatMessageEntity>

    @Query(
        "SELECT id, itemId, senderName, senderEmail, text, timestampMillis, syncStatus " +
                "FROM chat_messages WHERE itemId = :itemId ORDER BY timestampMillis ASC"
    )
    fun observeMessagesForItem(itemId: String): Flow<List<ChatMessageEntity>>

    @Query(
        "SELECT taskKey, status, progressPercent, matchedPairsCount, summaryText, exportFileName, updatedAtMillis " +
                "FROM background_tasks WHERE taskKey = :taskKey LIMIT 1"
    )
    fun observeBackgroundTask(taskKey: String): Flow<BackgroundTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBackgroundTask(task: BackgroundTaskEntity)

    @Query("SELECT COUNT(id) FROM lost_items")
    suspend fun getItemsCount(): Int

    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items WHERE id = :itemId LIMIT 1"
    )
    suspend fun getItemById(itemId: String): LostItemEntity?

    @Query(
        "SELECT id, type, category, description, location, createdAtMillis, updatedAtMillis, " +
                "changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus, secretMarks " +
                "FROM lost_items WHERE syncStatus != 'SYNCED'"
    )
    suspend fun getUnsyncedItems(): List<LostItemEntity>

    @Query(
        "SELECT id, itemId, senderName, senderEmail, text, timestampMillis, syncStatus " +
                "FROM chat_messages WHERE syncStatus != 'SYNCED'"
    )
    suspend fun getUnsyncedMessages(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<LostItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: LostItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<ChatMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("UPDATE chat_messages SET syncStatus = :status, timestampMillis = :timestampMillis WHERE id = :messageId")
    suspend fun updateMessageSyncStatus(messageId: String, status: SyncStatus, timestampMillis: Long)

    @Query("UPDATE lost_items SET syncStatus = :status WHERE id = :itemId")
    suspend fun updateItemSyncStatus(itemId: String, status: SyncStatus)

    @Query("DELETE FROM lost_items WHERE id = :itemId")
    suspend fun deleteItemById(itemId: String)

    @Query("DELETE FROM chat_messages WHERE itemId = :itemId")
    suspend fun deleteMessagesForItem(itemId: String)

    @Query("DELETE FROM lost_items WHERE LOWER(ownerEmail) != LOWER(:activeUserEmail) AND syncStatus = 'SYNCED'")
    suspend fun deleteCachedPublicItems(activeUserEmail: String)

    @Query("DELETE FROM lost_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM chat_messages")
    suspend fun deleteAllMessages()

    @Transaction
    suspend fun clearAllCacheTransaction() {
        deleteAllMessages()
        deleteAllItems()
    }

    @Transaction
    suspend fun deleteItemWithMessagesTransaction(itemId: String) {
        deleteMessagesForItem(itemId)
        deleteItemById(itemId)
    }

    @Transaction
    suspend fun syncServerSnapshotTransaction(
        serverItems: List<LostItemEntity>,
        serverMessages: List<ChatMessageEntity>
    ) {
        val pendingItems = getUnsyncedItems().associateBy { it.id }
        val mergedItems = serverItems.map { serverEntity ->
            val localPending = pendingItems[serverEntity.id]
            if (localPending != null && localPending.syncStatus == SyncStatus.PENDING) {
                localPending.copy(syncStatus = SyncStatus.SYNCED)
            } else {
                serverEntity.copy(syncStatus = SyncStatus.SYNCED)
            }
        }
        val extraPendingItems = pendingItems.values
            .filter { pending -> serverItems.none { it.id == pending.id } }
            .map { it.copy(syncStatus = SyncStatus.SYNCED) }

        upsertItems(mergedItems + extraPendingItems)

        val pendingMessages = getUnsyncedMessages().map {
            it.copy(syncStatus = SyncStatus.SYNCED)
        }
        if (serverMessages.isNotEmpty() || pendingMessages.isNotEmpty()) {
            upsertMessages(serverMessages + pendingMessages)
        }
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE lost_items ADD COLUMN secretMarks TEXT")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `background_tasks` (" +
                    "`taskKey` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`progressPercent` INTEGER NOT NULL, " +
                    "`matchedPairsCount` INTEGER NOT NULL, " +
                    "`summaryText` TEXT NOT NULL, " +
                    "`exportFileName` TEXT, " +
                    "`updatedAtMillis` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`taskKey`))"
        )
    }
}

@Database(
    entities = [LostItemEntity::class, ChatMessageEntity::class, BackgroundTaskEntity::class],
    version = 3,
    exportSchema = true
)
@TypeConverters(FindMeTypeConverters::class)
abstract class FindMeDatabase : RoomDatabase() {
    abstract fun lostItemDao(): LostItemDao

    companion object {
        @Volatile
        private var instance: FindMeDatabase? = null

        fun getInstance(context: Context): FindMeDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FindMeDatabase::class.java,
                    "findme_offline_database.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

interface LostItemsLocalDataSource {
    fun observeAllItems(): Flow<List<LostItemEntity>>
    fun observeItemsWithMessages(): Flow<List<LostItemWithMessages>>
    fun observeAllMessages(): Flow<List<ChatMessageEntity>>
    fun observeMessagesForItem(itemId: String): Flow<List<ChatMessageEntity>>
    fun observeBackgroundTask(taskKey: String): Flow<BackgroundTaskEntity?>
    suspend fun upsertBackgroundTask(task: BackgroundTaskEntity)
    suspend fun getItemsCount(): Int
    suspend fun getItemById(itemId: String): LostItemEntity?
    suspend fun upsertItem(item: LostItemEntity)
    suspend fun upsertMessage(message: ChatMessageEntity)
    suspend fun updateMessageSyncStatus(messageId: String, status: SyncStatus, timestampMillis: Long)
    suspend fun deleteItemWithMessages(itemId: String)
    suspend fun clearPublicFeedCache(activeUserEmail: String)
    suspend fun clearAllCache()
    suspend fun saveServerSnapshotInTransaction(
        items: List<LostItemEntity>,
        messages: List<ChatMessageEntity>
    )
}

class RoomLostItemsLocalDataSource @Inject constructor(
    private val dao: LostItemDao
) : LostItemsLocalDataSource {
    override fun observeAllItems(): Flow<List<LostItemEntity>> =
        dao.observeAllItems()

    override fun observeItemsWithMessages(): Flow<List<LostItemWithMessages>> =
        dao.observeItemsWithMessages()

    override fun observeAllMessages(): Flow<List<ChatMessageEntity>> =
        dao.observeAllMessages()

    override fun observeMessagesForItem(itemId: String): Flow<List<ChatMessageEntity>> =
        dao.observeMessagesForItem(itemId)

    override fun observeBackgroundTask(taskKey: String): Flow<BackgroundTaskEntity?> =
        dao.observeBackgroundTask(taskKey)

    override suspend fun upsertBackgroundTask(task: BackgroundTaskEntity) {
        dao.upsertBackgroundTask(task)
    }

    override suspend fun getItemsCount(): Int =
        dao.getItemsCount()

    override suspend fun getItemById(itemId: String): LostItemEntity? =
        dao.getItemById(itemId)

    override suspend fun upsertItem(item: LostItemEntity) {
        dao.upsertItem(item)
    }

    override suspend fun upsertMessage(message: ChatMessageEntity) {
        dao.upsertMessage(message)
    }

    override suspend fun updateMessageSyncStatus(
        messageId: String,
        status: SyncStatus,
        timestampMillis: Long
    ) {
        dao.updateMessageSyncStatus(messageId, status, timestampMillis)
    }

    override suspend fun deleteItemWithMessages(itemId: String) {
        dao.deleteItemWithMessagesTransaction(itemId)
    }

    override suspend fun clearPublicFeedCache(activeUserEmail: String) {
        dao.deleteCachedPublicItems(activeUserEmail)
    }

    override suspend fun clearAllCache() {
        dao.clearAllCacheTransaction()
    }

    override suspend fun saveServerSnapshotInTransaction(
        items: List<LostItemEntity>,
        messages: List<ChatMessageEntity>
    ) {
        dao.syncServerSnapshotTransaction(items, messages)
    }
}