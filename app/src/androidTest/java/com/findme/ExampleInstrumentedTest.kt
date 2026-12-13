package com.findme

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {

    @Test
    fun migration1To3KeepsExistingItemsAndAddsBackgroundTasksTable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "findme_migration_test.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `lost_items` (" +
                            "`id` TEXT NOT NULL, " +
                            "`type` TEXT NOT NULL, " +
                            "`category` TEXT NOT NULL, " +
                            "`description` TEXT NOT NULL, " +
                            "`location` TEXT NOT NULL, " +
                            "`createdAtMillis` INTEGER NOT NULL, " +
                            "`updatedAtMillis` INTEGER, " +
                            "`changeNote` TEXT, " +
                            "`ownerEmail` TEXT NOT NULL, " +
                            "`isVerified` INTEGER NOT NULL, " +
                            "`photoAttachment` TEXT NOT NULL, " +
                            "`iconType` TEXT NOT NULL, " +
                            "`syncStatus` TEXT NOT NULL, " +
                            "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `chat_messages` (" +
                            "`id` TEXT NOT NULL, " +
                            "`itemId` TEXT NOT NULL, " +
                            "`senderName` TEXT NOT NULL, " +
                            "`senderEmail` TEXT NOT NULL, " +
                            "`text` TEXT NOT NULL, " +
                            "`timestampMillis` INTEGER NOT NULL, " +
                            "`syncStatus` TEXT NOT NULL, " +
                            "PRIMARY KEY(`id`))"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_messages_itemId` ON `chat_messages` (`itemId`)"
                )
                db.execSQL(
                    "INSERT INTO lost_items (" +
                            "id, type, category, description, location, createdAtMillis, " +
                            "updatedAtMillis, changeNote, ownerEmail, isVerified, photoAttachment, iconType, syncStatus" +
                            ") VALUES (" +
                            "'lost_test_1', 'LOST', 'Потеряна электроника', 'Смартфон', 'МИФИ', 1762516800000, " +
                            "NULL, NULL, 'nz.vitro@gmail.com', 1, 'PHONE_PHOTO', 'ELECTRONICS', 'SYNCED'" +
                            ")"
                )
            }

            override fun onUpgrade(
                db: androidx.sqlite.db.SupportSQLiteDatabase,
                oldVersion: Int,
                newVersion: Int
            ) = Unit
        }

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(callback)
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        val migratedDb = Room.databaseBuilder(
            context,
            FindMeDatabase::class.java,
            dbName
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()

        runBlocking {
            val dao = migratedDb.lostItemDao()
            val loaded = dao.getItemById("lost_test_1")
            assertNotNull(loaded)
            assertEquals("Потеряна электроника", loaded?.category)
            assertNull(loaded?.secretMarks)

            val task = BackgroundTaskEntity(
                taskKey = BACKGROUND_TASK_DB_KEY,
                status = "SUCCEEDED",
                progressPercent = 100,
                matchedPairsCount = 2,
                summaryText = "Done",
                exportFileName = "audit.json",
                updatedAtMillis = 1762516900000L
            )
            dao.upsertBackgroundTask(task)
            val savedTask = dao.observeBackgroundTask(BACKGROUND_TASK_DB_KEY).first()
            assertNotNull(savedTask)
            assertEquals("SUCCEEDED", savedTask?.status)
            assertEquals(2, savedTask?.matchedPairsCount)
        }

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun relatedEntitiesAndTransactionSyncWorkAtomically() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, FindMeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.lostItemDao()

        val item = LostItemEntity(
            id = "found_rel_1",
            type = ItemType.FOUND,
            category = "Найдена электроника",
            description = "Наушники",
            location = "Бауманская",
            createdAtMillis = 1762516800000L,
            ownerEmail = "a.smirnov@mephi.ru",
            isVerified = true,
            photoAttachment = PhotoAttachment.PHONE_PHOTO,
            iconType = IconCategory.ELECTRONICS,
            syncStatus = SyncStatus.SYNCED,
            secretMarks = "Кейс с наклейкой"
        )
        val message = ChatMessageEntity(
            id = "msg_rel_1",
            itemId = "found_rel_1",
            senderName = "Анастасия Зотова",
            senderEmail = "nz.vitro@gmail.com",
            text = "Это мои наушники!",
            timestampMillis = 1762516900000L,
            syncStatus = SyncStatus.SYNCED
        )

        dao.syncServerSnapshotTransaction(listOf(item), listOf(message))

        val relationList = dao.observeItemsWithMessages().first()
        assertEquals(1, relationList.size)
        assertEquals("found_rel_1", relationList.single().item.id)
        assertEquals(1, relationList.single().messages.size)
        assertEquals("Это мои наушники!", relationList.single().messages.single().text)

        db.close()
    }
}