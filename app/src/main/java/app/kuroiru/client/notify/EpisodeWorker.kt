package app.kuroiru.client.notify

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
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.kuroiru.client.App
import app.kuroiru.client.MainActivity
import app.kuroiru.client.R
import app.kuroiru.client.data.ApiException
import app.kuroiru.client.data.SITE
import app.kuroiru.client.data.dueAlerts
import app.kuroiru.client.data.markNotified
import java.util.concurrent.TimeUnit

private const val CHANNEL = "episodes"
private const val WORK = "episode-check"

fun canNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
    (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

fun scheduleAlerts(context: Context, on: Boolean) {
    val work = WorkManager.getInstance(context)
    if (!on) {
        work.cancelUniqueWork(WORK)
        return
    }
    val request = PeriodicWorkRequestBuilder<EpisodeWorker>(6, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
}

class EpisodeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        if (!app.library.state.value.alerts || !canNotify(app)) return Result.success()
        // Progress made on the website should not cause an alert here.
        app.sync.run(pull = true)
        val state = app.library.state.value
        val airing = try { app.api.home(fresh = true).airing } catch (_: ApiException) { return Result.retry() }
        val due = dueAlerts(state.entries, airing)

        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, app.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        for ((entry, episode) in due) {
            val open = Intent(Intent.ACTION_VIEW, "$SITE/anime/${entry.id}".toUri(), app, MainActivity::class.java)
            manager.notify(
                entry.id,
                NotificationCompat.Builder(app, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(entry.name)
                    .setContentText(app.getString(R.string.notif_text, episode))
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(app, entry.id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                    .build(),
            )
        }
        app.library.update { s -> s.copy(entries = markNotified(s.entries, airing)) }
        return Result.success()
    }
}
