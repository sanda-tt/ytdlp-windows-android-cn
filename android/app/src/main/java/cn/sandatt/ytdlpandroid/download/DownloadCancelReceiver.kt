package cn.sandatt.ytdlpandroid.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DownloadCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadForegroundService.ACTION_CANCEL) return
        context.startService(
            Intent(context, DownloadForegroundService::class.java)
                .setAction(DownloadForegroundService.ACTION_CANCEL)
                .putExtra(DownloadForegroundService.EXTRA_TASK_ID, intent.getStringExtra(DownloadForegroundService.EXTRA_TASK_ID)),
        )
    }
}
