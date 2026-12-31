package com.majra.app.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.majra.app.MainActivity
import com.majra.app.MajraApp
import com.majra.app.R
import com.majra.app.data.Formatters
import com.majra.app.data.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MajraDownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat(buildNotification("مَجْرَى يعمل في الخلفية", "جاري تحضير التحميلات…", 0, true))

        val engine = (application as MajraApp).engine
        serviceScope.launch {
            engine.activeJobs.collectLatest { jobs ->
                if (jobs.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collectLatest
                }
                val top = jobs.firstOrNull { it.status == JobStatus.DOWNLOADING || it.status == JobStatus.MERGING }
                    ?: jobs.first()
                val title = if (jobs.size == 1) top.title else "${jobs.size} تحميلات نشطة"
                val content = buildString {
                    append(top.stageText)
                    if (top.speedBytesPerSec > 0) {
                        append(" · ")
                        append(Formatters.fmtSpeed(top.speedBytesPerSec))
                    }
                }
                val indeterminate = top.status == JobStatus.QUEUED ||
                    top.status == JobStatus.META ||
                    top.status == JobStatus.MERGING
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(
                    NOTIFICATION_ID,
                    buildNotification(title, content, top.percent.toInt(), indeterminate, top.id)
                )
            }
        }
    }

    /**
     * Android 15+ calls this when the cumulative dataSync foreground budget (6h/24h)
     * is exhausted. Persist the queue, stop yt-dlp workers and shut the service down
     * promptly; remaining jobs resume on the next app launch.
     */
    override fun onTimeout(startId: Int) {
        Log.w(TAG, "dataSync foreground timeout reached; preserving queue and stopping service")
        val engine = (application as MajraApp).engine
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            runCatching { engine.onForegroundServiceTimeout() }
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf(startId)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_JOB) {
            val jobId = intent.getStringExtra(EXTRA_JOB_ID)
            if (!jobId.isNullOrEmpty()) {
                val engine = (application as MajraApp).engine
                serviceScope.launch { engine.cancelJob(jobId) }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        indeterminate: Boolean,
        cancelJobId: String? = null
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, MajraApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_majra)
            .setContentTitle(title)
            .setContentText(content)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setProgress(100, progress.coerceIn(0, 100), indeterminate)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (cancelJobId != null) {
            val cancelIntent = PendingIntent.getService(
                this,
                cancelJobId.hashCode(),
                Intent(this, MajraDownloadService::class.java).apply {
                    action = ACTION_CANCEL_JOB
                    putExtra(EXTRA_JOB_ID, cancelJobId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "إلغاء", cancelIntent)
        }

        return builder.build()
    }

    companion object {
        private const val TAG = "MajraDownloadService"
        const val NOTIFICATION_ID = 2501
        private const val ACTION_CANCEL_JOB = "com.majra.app.CANCEL_JOB"
        private const val EXTRA_JOB_ID = "job_id"

        fun start(context: Context) {
            val intent = Intent(context, MajraDownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopIfIdle(context: Context) {
            context.stopService(Intent(context, MajraDownloadService::class.java))
        }
    }
}
