package cn.sandatt.ytdlpandroid.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import cn.sandatt.ytdlpandroid.MainActivity
import cn.sandatt.ytdlpandroid.R
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import kotlin.math.roundToInt

object DownloadNotifications {
    const val CHANNEL_ID = "download_progress"
    const val NOTIFICATION_ID = 1001

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.download_channel_description)
                setShowBadge(false)
            },
        )
    }

    fun build(
        context: Context,
        task: DownloadTaskEntity,
        status: String = task.statusText,
        progress: Float = task.progress,
    ) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_app)
        .setContentTitle(task.title.take(70))
        .setContentText(status)
        .setSubText("视频下载器")
        .setOnlyAlertOnce(true)
        .setOngoing(true)
        .setContentIntent(openAppIntent(context))
        .setProgress(100, progress.coerceIn(0f, 100f).roundToInt(), progress < 0)
        .addAction(
            0,
            context.getString(R.string.notification_cancel),
            cancelIntent(context, task.id),
        )
        .build()

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun cancelIntent(context: Context, taskId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        1,
        Intent(context, DownloadCancelReceiver::class.java)
            .setAction(DownloadForegroundService.ACTION_CANCEL)
            .putExtra(DownloadForegroundService.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
