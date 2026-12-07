package com.phototidy.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.phototidy.app.data.Library
import com.phototidy.app.data.ScanEngine
import com.phototidy.app.data.TakeoutPlan
import com.phototidy.app.data.TakeoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs a scan in the background with a progress notification, so you can leave the app while it works.
 */
class ScanService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val lib = Library.valueOf(intent?.getStringExtra(EXTRA_LIBRARY) ?: Library.DEVICE.name)
        val plan = planFrom(intent)
        createChannels()
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        startForeground(PROGRESS_ID, progressNotification("Starting scan…", 0, 0), type)
        if (ScanEngine.progress.value.running) return START_NOT_STICKY // one scan at a time

        val progressJob = scope.launch {
            ScanEngine.progress.collectLatest { p ->
                if (p.running) {
                    val text = if (p.total > 0) "${p.phase}: ${p.done} of ${p.total}" else p.phase
                    manager().notify(PROGRESS_ID, progressNotification(text, p.done, p.total))
                    delay(1000) // at most one update per second
                }
            }
        }
        scope.launch {
            when {
                lib == Library.DEVICE -> ScanEngine.scanDevice(this@ScanService)
                lib == Library.CLOUDS -> ScanEngine.scanClouds(this@ScanService)
                lib == Library.ALL -> ScanEngine.scanAll(this@ScanService)
                plan == null -> ScanEngine.regroupTakeout(this@ScanService)
                plan is TakeoutPlan.Picker -> ScanEngine.scanPicker(this@ScanService, plan.token, plan.sessionId)
                else -> ScanEngine.scanTakeout(this@ScanService, TakeoutState.files(this@ScanService), plan)
            }
            progressJob.cancel()
            if (ScanEngine.lastSummary.isNotBlank()) manager().notify(DONE_ID, doneNotification(ScanEngine.lastSummary))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun manager(): NotificationManager = getSystemService(NotificationManager::class.java)!!

    private fun createChannels() {
        manager().createNotificationChannel(NotificationChannel(CH_PROGRESS, "Scan progress", NotificationManager.IMPORTANCE_LOW))
        manager().createNotificationChannel(NotificationChannel(CH_DONE, "Scan finished", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun progressNotification(text: String, done: Int, total: Int): Notification =
        Notification.Builder(this, CH_PROGRESS)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Photo Tidy is scanning")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, total == 0)
            .setContentIntent(openApp())
            .build()

    private fun doneNotification(text: String): Notification =
        Notification.Builder(this, CH_DONE)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("Scan finished")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()

    companion object {
        private const val CH_PROGRESS = "scan_progress"
        private const val CH_DONE = "scan_done"
        private const val PROGRESS_ID = 1
        private const val DONE_ID = 2
        private const val EXTRA_LIBRARY = "library"
        private const val EXTRA_PLAN = "plan"
        private const val EXTRA_FROM = "from"
        private const val EXTRA_TO = "to"
        private const val EXTRA_COUNT = "count"
        private const val EXTRA_TOKEN = "token"
        private const val EXTRA_SESSION = "session"

        /** [plan] = null for Google Photos means: just regroup what was already read. */
        fun start(ctx: Context, library: Library, plan: TakeoutPlan? = null) {
            val i = Intent(ctx, ScanService::class.java)
                .putExtra(EXTRA_LIBRARY, library.name)
            when (plan) {
                null -> {}
                TakeoutPlan.All -> i.putExtra(EXTRA_PLAN, "all")
                is TakeoutPlan.Dates -> i.putExtra(EXTRA_PLAN, "dates").putExtra(EXTRA_FROM, plan.fromMs).putExtra(EXTRA_TO, plan.toMs)
                is TakeoutPlan.NextBatch -> i.putExtra(EXTRA_PLAN, "batch").putExtra(EXTRA_COUNT, plan.count)
                is TakeoutPlan.Picker -> i.putExtra(EXTRA_PLAN, "picker").putExtra(EXTRA_TOKEN, plan.token).putExtra(EXTRA_SESSION, plan.sessionId)
            }
            ctx.startForegroundService(i)
        }

        private fun planFrom(i: Intent?): TakeoutPlan? = when (i?.getStringExtra(EXTRA_PLAN)) {
            "all" -> TakeoutPlan.All
            "dates" -> TakeoutPlan.Dates(i.getLongExtra(EXTRA_FROM, 0), i.getLongExtra(EXTRA_TO, Long.MAX_VALUE))
            "batch" -> TakeoutPlan.NextBatch(i.getIntExtra(EXTRA_COUNT, 2000))
            "picker" -> TakeoutPlan.Picker(i.getStringExtra(EXTRA_TOKEN) ?: "", i.getStringExtra(EXTRA_SESSION) ?: "")
            else -> null
        }
    }
}
