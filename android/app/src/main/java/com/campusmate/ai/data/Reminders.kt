package com.campusmate.ai.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.campusmate.ai.MainActivity
import com.campusmate.ai.R
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * "Due tomorrow" reminders for tasks, notices and placement drives.
 * The server decides what is due tomorrow (GET /notifications, kind = "deadline"); this class turns each of
 * those into a system notification once per day, both while the app is open and from a background worker.
 */
object Reminders {
    private const val CHANNEL = "deadlines"
    private const val WORK = "deadline-reminders"

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Deadline reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Tasks, notices and placement drives that are due tomorrow" })
        }
    }

    /** Runs every few hours in the background (WorkManager timing is approximate by design) while signed in. */
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancel(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork(WORK) }

    /** Posts a system notification for each deadline item not yet announced today. */
    fun announce(ctx: Context, items: List<Notif>) {
        // deadlines repeat once per day while still due; meeting updates are announced exactly once
        val due = items.filter { it.kind == "deadline" || (it.kind == "meeting" && !it.read) }
        if (due.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(ctx)
        val sp = Network.store.prefs
        val today = LocalDate.now().toString()
        val seen = sp.getStringSet("announced", emptySet())!!.filter { it.endsWith("|$today") || it.endsWith("|once") }.toMutableSet()
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        due.forEach { n ->
            val key = "${n.id}|${if (n.kind == "meeting") "once" else today}"
            if (key in seen) return@forEach
            val note = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_reminder).setContentTitle(n.title).setContentText(n.body)
                .setSubText(n.by?.let { "From $it" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.body))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true).setContentIntent(open).build()
            runCatching { NotificationManagerCompat.from(ctx).notify(n.id.hashCode(), note) }.onSuccess { seen += key }
        }
        sp.edit().putStringSet("announced", seen).apply()
    }
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        Network.ensureStore(applicationContext)
        if (Network.store.token == null) return Result.success()
        return try {
            Reminders.announce(applicationContext, Network.api.notifications().items); Result.success()
        } catch (e: retrofit2.HttpException) { Result.success() }  // signed out / expired: nothing to remind
        catch (e: java.io.IOException) { Result.retry() }
    }
}
