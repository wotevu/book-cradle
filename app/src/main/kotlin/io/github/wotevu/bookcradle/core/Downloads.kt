package io.github.wotevu.bookcradle.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** The one job that downloads books, see [DownloadWorker]. */
const val DOWNLOADS = "downloads"

/** Lets [Fetcher] download with WorkManager, which keeps the work, except after a force stop. */
fun openDownloads(context: Context) {
    val app = context.applicationContext
    Fetcher.open({ wifi(app) }) { now -> download(app, now) }
}

private fun download(app: Context, now: Boolean) {
    // Any network works, also one without internet access: the server is often on the local
    // network.
    val network =
        NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
    WorkManager.getInstance(app)
        .enqueueUniqueWork(
            DOWNLOADS,
            if (now) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequest.Builder(DownloadWorker::class.java)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkRequest(network, NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build(),
        )
}

private fun wifi(app: Context): Boolean {
    val m = app.getSystemService(ConnectivityManager::class.java)
    val c = m.getNetworkCapabilities(m.activeNetwork ?: return false) ?: return false
    return c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
        c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}
