package cn.sandatt.ytdlpandroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import cn.sandatt.ytdlpandroid.ui.DownloadViewModel
import cn.sandatt.ytdlpandroid.ui.VideoDownloaderApp
import cn.sandatt.ytdlpandroid.ui.theme.VideoDownloaderTheme

class MainActivity : ComponentActivity() {
    private val viewModel: DownloadViewModel by viewModels()
    private var pendingDownloadAfterPermission = false

    private val legacyStoragePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestNotificationThenStart()
        else {
            pendingDownloadAfterPermission = false
            viewModel.reportNotice("Android 9 及更早版本需要存储权限才能保存到下载目录。")
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) viewModel.reportNotice("通知未授权：下载仍会继续，但后台进度不会显示在通知栏。")
        if (pendingDownloadAfterPermission) {
            pendingDownloadAfterPermission = false
            viewModel.startDownload(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveShare(intent)
        enableEdgeToEdge()
        setContent {
            VideoDownloaderTheme {
                VideoDownloaderApp(
                    viewModel = viewModel,
                    onRequestDownload = ::requestDownload,
                )
            }
        }
        viewModel.resumeQueuedDownloads(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
    }

    private fun receiveShare(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let(viewModel::setLink)
        }
    }

    private fun requestDownload() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadAfterPermission = true
            legacyStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        requestNotificationThenStart()
    }

    private fun requestNotificationThenStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownloadAfterPermission = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        pendingDownloadAfterPermission = false
        viewModel.startDownload(this)
    }
}
