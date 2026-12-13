package com.findme

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val OPERATIONS_CHANNEL_ID = "findme_background_operations"
const val UNIQUE_SYNC_WORK_NAME = "findme_blind_search_sync_chain"
const val UNIQUE_PERIODIC_WORK_NAME = "findme_periodic_catalog_sync"
const val BACKGROUND_TASK_DB_KEY = "blind_search_and_trace_task"
const val KEY_PROGRESS_PERCENT = "percent"
const val KEY_MATCHES_COUNT = "matches_count"
const val KEY_SYNCED_PENDING_COUNT = "synced_pending_count"
const val KEY_EXPORT_FILE_NAME = "export_file_name"
private const val NOTIFICATION_PROGRESS_ID = 1001
private const val NOTIFICATION_RESULT_ID = 1002

fun createOperationsChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channelName = context.getString(R.string.notif_channel_operations_name)
        val channelDesc = context.getString(R.string.notif_channel_operations_desc)
        val channel = NotificationChannel(
            OPERATIONS_CHANNEL_ID,
            channelName,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = channelDesc
        }
        context.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }
}

fun hasNotificationPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
}

private fun buildOpenAppPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

private fun buildProgressNotification(
    context: Context,
    workId: UUID,
    title: String,
    subtitle: String,
    percent: Int
) = NotificationCompat.Builder(context, OPERATIONS_CHANNEL_ID)
    .setSmallIcon(android.R.drawable.stat_notify_sync)
    .setContentTitle(title)
    .setContentText(subtitle)
    .setContentIntent(buildOpenAppPendingIntent(context))
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setProgress(100, percent.coerceIn(0, 100), false)
    .addAction(
        android.R.drawable.ic_menu_close_clear_cancel,
        context.getString(R.string.action_cancel),
        WorkManager.getInstance(context).createCancelPendingIntent(workId)
    )
    .build()

@SuppressLint("MissingPermission")
private fun showProgressNotificationIfAllowed(
    context: Context,
    workId: UUID,
    title: String,
    subtitle: String,
    percent: Int
) {
    createOperationsChannel(context)
    if (!hasNotificationPermission(context)) return
    val notification = buildProgressNotification(context, workId, title, subtitle, percent)
    NotificationManagerCompat.from(context).notify(NOTIFICATION_PROGRESS_ID, notification)
}

@SuppressLint("MissingPermission")
private fun showResultNotificationIfAllowed(
    context: Context,
    title: String,
    message: String
) {
    createOperationsChannel(context)
    NotificationManagerCompat.from(context).cancel(NOTIFICATION_PROGRESS_ID)
    if (!hasNotificationPermission(context)) return
    val notification = NotificationCompat.Builder(context, OPERATIONS_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_notify_sync)
        .setContentTitle(title)
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setContentIntent(buildOpenAppPendingIntent(context))
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(NOTIFICATION_RESULT_ID, notification)
}

class BlindSearchSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        createOperationsChannel(applicationContext)
        val notification = buildProgressNotification(
            context = applicationContext,
            workId = id,
            title = applicationContext.getString(R.string.worker_sync_title),
            subtitle = applicationContext.getString(R.string.worker_step_syncing),
            percent = 10
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_PROGRESS_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_PROGRESS_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        val dao = FindMeDatabase.getInstance(applicationContext).lostItemDao()
        return try {
            updateStage(
                dao = dao,
                percent = 15,
                matchedCount = 0,
                summary = applicationContext.getString(R.string.worker_step_syncing)
            )
            delay(350.milliseconds)

            if (!LostItemsRepository.isOnline.value) {
                throw IOException("Network unavailable during background sync")
            }

            val pendingItems = dao.getUnsyncedItems()
            val pendingMessages = dao.getUnsyncedMessages()
            for (item in pendingItems) {
                currentCoroutineContext().ensureActive()
                dao.updateItemSyncStatus(item.id, SyncStatus.SYNCED)
            }
            for (msg in pendingMessages) {
                currentCoroutineContext().ensureActive()
                dao.updateMessageSyncStatus(msg.id, SyncStatus.SYNCED, System.currentTimeMillis())
            }

            updateStage(
                dao = dao,
                percent = 45,
                matchedCount = 0,
                summary = applicationContext.getString(R.string.worker_step_matching)
            )
            delay(400.milliseconds)

            val allItems = dao.getAllItemsSnapshot()
            val lostList = allItems.filter { it.type == ItemType.LOST }
            val foundList = allItems.filter { it.type == ItemType.FOUND }
            var matchedPairs = 0

            for (lost in lostList) {
                currentCoroutineContext().ensureActive()
                val hasMatch = foundList.any { found ->
                    found.iconType == lost.iconType && (
                            found.location.contains(lost.location.take(6), ignoreCase = true) ||
                                    lost.location.contains(found.location.take(6), ignoreCase = true) ||
                                    found.iconType == IconCategory.ELECTRONICS
                            )
                }
                if (hasMatch) {
                    matchedPairs++
                }
            }

            updateStage(
                dao = dao,
                percent = 60,
                matchedCount = matchedPairs,
                summary = applicationContext.getString(
                    R.string.worker_step_matched_summary,
                    matchedPairs
                )
            )
            delay(300.milliseconds)

            Result.success(
                workDataOf(
                    KEY_MATCHES_COUNT to matchedPairs,
                    KEY_SYNCED_PENDING_COUNT to (pendingItems.size + pendingMessages.size)
                )
            )
        } catch (cancelled: CancellationException) {
            updateCancelledInDb(dao)
            throw cancelled
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            if (runAttemptCount < 2) {
                dao.upsertBackgroundTask(
                    BackgroundTaskEntity(
                        taskKey = BACKGROUND_TASK_DB_KEY,
                        status = "RETRY",
                        progressPercent = 20,
                        matchedPairsCount = 0,
                        summaryText = applicationContext.getString(
                            R.string.worker_status_retrying,
                            runAttemptCount + 1
                        ),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                Result.retry()
            } else {
                markFailedInDb(dao, applicationContext.getString(R.string.worker_status_failed_network))
                Result.failure()
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            markFailedInDb(dao, applicationContext.getString(R.string.worker_status_failed_data))
            Result.failure()
        }
    }

    private suspend fun updateStage(
        dao: LostItemDao,
        percent: Int,
        matchedCount: Int,
        summary: String
    ) {
        setProgress(workDataOf(KEY_PROGRESS_PERCENT to percent))
        showProgressNotificationIfAllowed(
            context = applicationContext,
            workId = id,
            title = applicationContext.getString(R.string.worker_sync_title),
            subtitle = summary,
            percent = percent
        )
        dao.upsertBackgroundTask(
            BackgroundTaskEntity(
                taskKey = BACKGROUND_TASK_DB_KEY,
                status = "RUNNING",
                progressPercent = percent,
                matchedPairsCount = matchedCount,
                summaryText = summary,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private suspend fun updateCancelledInDb(dao: LostItemDao) {
        NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_PROGRESS_ID)
        dao.upsertBackgroundTask(
            BackgroundTaskEntity(
                taskKey = BACKGROUND_TASK_DB_KEY,
                status = "CANCELLED",
                progressPercent = 0,
                matchedPairsCount = 0,
                summaryText = applicationContext.getString(R.string.worker_status_cancelled),
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private suspend fun markFailedInDb(dao: LostItemDao, reason: String) {
        showResultNotificationIfAllowed(
            context = applicationContext,
            title = applicationContext.getString(R.string.worker_sync_title),
            message = reason
        )
        dao.upsertBackgroundTask(
            BackgroundTaskEntity(
                taskKey = BACKGROUND_TASK_DB_KEY,
                status = "FAILED",
                progressPercent = 0,
                matchedPairsCount = 0,
                summaryText = reason,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }
}

class DigitalTraceExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val dao = FindMeDatabase.getInstance(applicationContext).lostItemDao()
        val matchedCount = inputData.getInt(KEY_MATCHES_COUNT, 0)
        val syncedPendingCount = inputData.getInt(KEY_SYNCED_PENDING_COUNT, 0)
        var tempFile: File? = null

        return try {
            val exportStepText = applicationContext.getString(R.string.worker_step_exporting_trace)
            setProgress(workDataOf(KEY_PROGRESS_PERCENT to 80))
            showProgressNotificationIfAllowed(
                context = applicationContext,
                workId = id,
                title = applicationContext.getString(R.string.worker_sync_title),
                subtitle = exportStepText,
                percent = 80
            )
            dao.upsertBackgroundTask(
                BackgroundTaskEntity(
                    taskKey = BACKGROUND_TASK_DB_KEY,
                    status = "RUNNING",
                    progressPercent = 80,
                    matchedPairsCount = matchedCount,
                    summaryText = exportStepText,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            delay(400.milliseconds)

            val items = dao.getAllItemsSnapshot()
            val messages = dao.getAllMessagesSnapshot()

            val exportedFileName = withContext(Dispatchers.IO) {
                val targetDir = applicationContext.filesDir
                if (targetDir.usableSpace < 64 * 1024L) {
                    throw IOException("Insufficient storage space")
                }
                val tmp = File(applicationContext.cacheDir, "digital_trace_export.tmp")
                tempFile = tmp

                tmp.bufferedWriter().use { writer ->
                    writer.write("{\n")
                    writer.write("  \"compliance\": \"152-FZ / 374-FZ Digital Trace Report\",\n")
                    writer.write("  \"generated_at_millis\": ${System.currentTimeMillis()},\n")
                    writer.write("  \"blind_search_matches_count\": $matchedCount,\n")
                    writer.write("  \"reports_count\": ${items.size},\n")
                    writer.write("  \"chat_logs_count\": ${messages.size},\n")
                    writer.write("  \"chat_trace\": [\n")
                    messages.forEachIndexed { index, msg ->
                        currentCoroutineContext().ensureActive()
                        val comma = if (index < messages.lastIndex) "," else ""
                        writer.write(
                            "    {\"id\":\"${msg.id}\",\"item_id\":\"${msg.itemId}\",\"sender\":\"${msg.senderEmail}\",\"timestamp\":${msg.timestampMillis}}$comma\n"
                        )
                    }
                    writer.write("  ]\n")
                    writer.write("}\n")
                }

                if (!tmp.exists() || tmp.length() <= 0L) {
                    throw IOException("Generated digital trace file is empty")
                }

                val finalFile = File(targetDir, "findme_digital_trace_audit.json")
                tmp.copyTo(finalFile, overwrite = true)
                tmp.delete()
                finalFile.name
            }

            val completedSummary = applicationContext.getString(
                R.string.worker_status_completed_summary,
                matchedCount,
                syncedPendingCount,
                exportedFileName
            )

            setProgress(workDataOf(KEY_PROGRESS_PERCENT to 100))
            dao.upsertBackgroundTask(
                BackgroundTaskEntity(
                    taskKey = BACKGROUND_TASK_DB_KEY,
                    status = "SUCCEEDED",
                    progressPercent = 100,
                    matchedPairsCount = matchedCount,
                    summaryText = completedSummary,
                    exportFileName = exportedFileName,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )

            showResultNotificationIfAllowed(
                context = applicationContext,
                title = applicationContext.getString(R.string.worker_notif_done_title),
                message = completedSummary
            )

            Result.success(
                workDataOf(
                    KEY_MATCHES_COUNT to matchedCount,
                    KEY_EXPORT_FILE_NAME to exportedFileName
                )
            )
        } catch (cancelled: CancellationException) {
            tempFile?.delete()
            NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_PROGRESS_ID)
            dao.upsertBackgroundTask(
                BackgroundTaskEntity(
                    taskKey = BACKGROUND_TASK_DB_KEY,
                    status = "CANCELLED",
                    progressPercent = 0,
                    matchedPairsCount = matchedCount,
                    summaryText = applicationContext.getString(R.string.worker_status_cancelled),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            throw cancelled
        } catch (_: IOException) {
            tempFile?.delete()
            currentCoroutineContext().ensureActive()
            if (runAttemptCount < 2) {
                Result.retry()
            } else {
                markFailedInDb(dao, applicationContext.getString(R.string.worker_status_failed_network), matchedCount)
                Result.failure()
            }
        } catch (_: Exception) {
            tempFile?.delete()
            currentCoroutineContext().ensureActive()
            markFailedInDb(dao, applicationContext.getString(R.string.worker_status_failed_data), matchedCount)
            Result.failure()
        }
    }

    private suspend fun markFailedInDb(dao: LostItemDao, reason: String, matchedCount: Int) {
        showResultNotificationIfAllowed(
            context = applicationContext,
            title = applicationContext.getString(R.string.worker_sync_title),
            message = reason
        )
        dao.upsertBackgroundTask(
            BackgroundTaskEntity(
                taskKey = BACKGROUND_TASK_DB_KEY,
                status = "FAILED",
                progressPercent = 0,
                matchedPairsCount = matchedCount,
                summaryText = reason,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }
}

data class ChainExecutionState(
    val isRunning: Boolean,
    val activePercent: Int?
)

object BackgroundSyncScheduler {

    fun schedulePeriodicCatalogSync(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<BlindSearchSyncWorker>(
            1, TimeUnit.HOURS,
            15, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
    }

    fun startUniqueBlindSearchChain(context: Context) {
        createOperationsChannel(context)
        val networkConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val syncStep = OneTimeWorkRequestBuilder<BlindSearchSyncWorker>()
            .setConstraints(networkConstraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag(UNIQUE_SYNC_WORK_NAME)
            .build()

        val exportTraceStep = OneTimeWorkRequestBuilder<DigitalTraceExportWorker>()
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag(UNIQUE_SYNC_WORK_NAME)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .beginUniqueWork(
                UNIQUE_SYNC_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                syncStep
            )
            .then(exportTraceStep)
            .enqueue()
    }

    fun cancelBlindSearchChain(context: Context) {
        val appCtx = context.applicationContext
        WorkManager.getInstance(appCtx).cancelUniqueWork(UNIQUE_SYNC_WORK_NAME)
        NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_PROGRESS_ID)
        CoroutineScope(Dispatchers.IO).launch {
            val dao = FindMeDatabase.getInstance(appCtx).lostItemDao()
            dao.upsertBackgroundTask(
                BackgroundTaskEntity(
                    taskKey = BACKGROUND_TASK_DB_KEY,
                    status = "CANCELLED",
                    progressPercent = 0,
                    matchedPairsCount = 0,
                    summaryText = appCtx.getString(R.string.worker_status_cancelled),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun observeChainWorkInfos(context: Context): Flow<List<WorkInfo>> {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_SYNC_WORK_NAME)
    }

    fun observeChainExecutionState(context: Context): Flow<ChainExecutionState> {
        return observeChainWorkInfos(context).map { list ->
            val isActivelyExecuting = list.any { work ->
                work.state == WorkInfo.State.RUNNING || work.state == WorkInfo.State.ENQUEUED || work.state == WorkInfo.State.BLOCKED
            }
            val runningWork = list.firstOrNull { it.state == WorkInfo.State.RUNNING }
            val enqueuedWork = list.firstOrNull { it.state == WorkInfo.State.ENQUEUED }
            val percent = when {
                runningWork != null -> runningWork.progress.getInt(KEY_PROGRESS_PERCENT, 15)
                enqueuedWork != null -> 5
                else -> null
            }
            ChainExecutionState(
                isRunning = isActivelyExecuting,
                activePercent = percent
            )
        }
    }
}