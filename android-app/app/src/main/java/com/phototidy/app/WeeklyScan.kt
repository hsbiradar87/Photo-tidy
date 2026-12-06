package com.phototidy.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.phototidy.app.data.Library
import com.phototidy.app.data.ScanEngine
import java.util.concurrent.TimeUnit

/** Weekly check of the photos on this phone, while charging. Tells you how much space duplicates take. */
class WeeklyScanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ctx.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return Result.success()
        if (!ScanEngine.scanDevice(ctx)) return Result.success()
        val groups = ScanEngine.results.value[Library.DEVICE]?.groups.orEmpty()
        val bytes = groups.sumOf { it.reclaimableBytes }
        if (bytes >= MIN_BYTES) notify(ctx, groups.sumOf { it.photos.size - 1 }, bytes)
        return Result.success()
    }

    private fun notify(ctx: Context, extras: Int, bytes: Long) {
        val nm = ctx.getSystemService(NotificationManager::class.java)!!
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Weekly check", NotificationManager.IMPORTANCE_DEFAULT))
        val size = if (bytes >= 1L shl 30) "%.1f GB".format(bytes / (1L shl 30).toDouble()) else "%.0f MB".format(bytes / (1L shl 20).toDouble())
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("You could free $size")
            .setContentText("$extras duplicate photos found on this phone. Tap to review.")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(3, n)
    }

    companion object {
        private const val NAME = "weekly-scan"
        private const val CHANNEL = "weekly_check"
        private const val MIN_BYTES = 50L shl 20

        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            if (!on) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val req = PeriodicWorkRequestBuilder<WeeklyScanWorker>(7, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
