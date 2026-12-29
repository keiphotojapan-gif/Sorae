package com.music.sorae.data.discovery

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.music.sorae.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Explicit local reminders only, based on a sourced calendar date. No
 * exact-alarm permission, recurring poll, or user history sent upstream. */
internal object ReleaseReminders {
    private fun name(title: String, date: String, source: String) = "release-" +
        MessageDigest.getInstance("SHA-256").digest((title + "\u0000" + date + "\u0000" + source).toByteArray())
            .joinToString("") { "%02x".format(it) }
    internal fun isFutureDate(date: String) = runCatching { !LocalDate.parse(date).isBefore(LocalDate.now()) }.getOrDefault(false)
    internal fun timeFor(date: String, zone: ZoneId) = LocalDate.parse(date).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
    suspend fun isScheduled(context: Context, title: String, date: String, source: String): Boolean = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name(title, date, source)).get()
            .any { !it.state.isFinished }
    }
    suspend fun schedule(context: Context, title: String, date: String, source: String) = withContext(Dispatchers.IO) {
        require(isFutureDate(date) && title.isNotBlank())
        val uri = Uri.parse(source)
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
        val manager = context.getSystemService(NotificationManager::class.java) ?: error("notification_unavailable")
        manager.createNotificationChannel(NotificationChannel("release-reminders", "新譜の発売日", NotificationManager.IMPORTANCE_DEFAULT))
        require(manager.areNotificationsEnabled() && manager.getNotificationChannel("release-reminders")?.importance != NotificationManager.IMPORTANCE_NONE)
        val at = timeFor(date, ZoneId.systemDefault())
        val work = OneTimeWorkRequestBuilder<ReleaseReminderWorker>()
            .setInputData(workDataOf("title" to title.take(200), "source" to source.take(2000), "at" to at))
            .setInitialDelay((at - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(name(title, date, source), ExistingWorkPolicy.REPLACE, work).result.get()
        Unit
    }
    suspend fun cancel(context: Context, title: String, date: String, source: String) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(name(title, date, source)).result.get()
        Unit
    }
}

class ReleaseReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val title = inputData.getString("title") ?: return Result.failure()
        val uri = Uri.parse(inputData.getString("source") ?: return Result.failure())
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null) return Result.failure()
        if (System.currentTimeMillis() - inputData.getLong("at", 0) > 48L * 60 * 60 * 1000) return Result.success()
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return Result.failure()
        if (!manager.areNotificationsEnabled()) return Result.success()
        manager.createNotificationChannel(NotificationChannel("release-reminders", "新譜の発売日", NotificationManager.IMPORTANCE_DEFAULT))
        val click = PendingIntent.getActivity(applicationContext, id.hashCode(),
            Intent(Intent.ACTION_VIEW, uri), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(applicationContext, "release-reminders")
            .setSmallIcon(R.drawable.ic_notification_logo)
            .setContentTitle(title).setContentText("登録した発売日になりました。公式情報をご確認ください。")
            .setContentIntent(click).setAutoCancel(true).build()
        return try { manager.notify(id.hashCode(), notification); Result.success() }
        catch (_: SecurityException) { Result.success() }
    }
}
