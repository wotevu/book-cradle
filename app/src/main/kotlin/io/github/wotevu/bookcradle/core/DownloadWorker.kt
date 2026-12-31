package io.github.wotevu.bookcradle.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.wotevu.bookcradle.R
import io.github.wotevu.bookcradle.res.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * WorkManager worker around [Fetcher.run]: runs as a foreground service and shows progress in a
 * notification.
 */
class DownloadWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    private val notes = context.getSystemService(NotificationManager::class.java)
    private var told = 0L
    private var last = ""

    override suspend fun doWork(): Result {
        notes.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                say(Res.string.download_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        // A long download needs a foreground notification. Starting it from the background may be
        // refused; then the work gets only a few minutes per run.
        try {
            withTimeoutOrNull(10_000) {
                setForeground(
                    ForegroundInfo(
                        NOW,
                        note(say(Res.string.download_running), 0f, 0),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
        try {
            return if (Fetcher.run(runAttemptCount, { isStopped }, ::tell, ::lost)) Result.success()
            else Result.retry()
        } finally {
            notes.cancel(NOW)
        }
    }

    private fun tell(title: String, part: Float, left: Int) {
        val now = SystemClock.elapsedRealtime()
        // Android drops notifications that are updated many times a second.
        if (title == last && now - told < 500) return
        last = title
        told = now
        notes.notify(NOW, note(title, part, left))
    }

    private fun note(title: String, part: Float, left: Int): Notification =
        Notification.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(
                if (left > 1)
                    say(
                        Res.plurals.download_left,
                        left - 1,
                        left - 1,
                    )
                else null
            )
            .setProgress(100, (part * 100).toInt().coerceAtLeast(0), part <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(library())
            .addAction(
                Notification.Action.Builder(
                        null,
                        say(if (left > 1) Res.string.download_cancel_all else Res.string.cancel),
                        PendingIntent.getBroadcast(
                            applicationContext,
                            0,
                            Intent(applicationContext, Cancel::class.java),
                            PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                    .build()
            )
            .build()

    private fun lost(b: Book, e: Exception) =
        notes.notify(
            "${b.id}",
            LOST,
            Notification.Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(say(Res.string.download_lost, b.title))
                .setContentText(e.message)
                .setAutoCancel(true)
                .setContentIntent(library())
                .build(),
        )

    private fun library() =
        PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, io.github.wotevu.bookcradle.shell.ShellActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )

    /** Handles the cancel button of the notification. */
    class Cancel : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val p = goAsync()
            Work.run({ Fetcher.cancel() }, { p?.finish() }) { p?.finish() }
        }
    }

    companion object {
        const val CHANNEL = "downloads"
        /** Notification id; 1 belongs to read aloud. */
        const val NOW = 2
        const val LOST = 3
    }
}
