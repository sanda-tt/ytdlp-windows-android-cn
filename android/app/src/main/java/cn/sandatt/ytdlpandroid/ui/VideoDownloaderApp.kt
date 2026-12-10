package cn.sandatt.ytdlpandroid.ui

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.sandatt.ytdlpandroid.data.DownloadState
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import cn.sandatt.ytdlpandroid.ui.theme.VideoDownloaderTheme
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

@Composable
fun VideoDownloaderApp(viewModel: DownloadViewModel, onRequestDownload: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(state.feedback) {
        state.feedback?.let {
            snackbars.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }
    VideoDownloaderScreen(
        state = state,
        snackbarHost = { SnackbarHost(snackbars) },
        onLinkChange = viewModel::setLink,
        onDownload = onRequestDownload,
        onCancel = viewModel::cancelDownload,
        onDeleteTask = viewModel::deleteTask,
        onNotice = viewModel::reportNotice,
    )
}

@Composable
private fun VideoDownloaderScreen(
    state: DownloadUiState,
    snackbarHost: @Composable () -> Unit,
    onLinkChange: (String) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDeleteTask: (DownloadTaskEntity, Boolean) -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    val tasks = state.recentTasks.filter { it.id != state.runningTask?.id }
        .filter { !savedOnly || it.state == DownloadState.COMPLETED.name }

    Scaffold(snackbarHost = snackbarHost, containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = scroll,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
            ) {
                item(key = "composer") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Downloading, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("视频下载器", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { openDownloads(context, onNotice) }) {
                            Icon(Icons.Outlined.FolderOpen, "打开系统下载目录", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text("新建下载", style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("复制视频链接，保存到手机。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(24.dp))
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                        Column(Modifier.padding(20.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("视频链接", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)?.coerceToText(context)?.toString()
                                        if (text.isNullOrBlank()) onNotice("剪贴板中没有可粘贴的文字。") else onLinkChange(text)
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) {
                                    Icon(Icons.Outlined.ContentPaste, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("粘贴")
                                }
                            }
                            BasicTextField(
                                value = state.linkText,
                                onValueChange = onLinkChange,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(top = 12.dp, bottom = 18.dp)
                                    .semantics { contentDescription = "视频链接或分享文案" },
                                minLines = 3,
                                maxLines = 5,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorationBox = { field ->
                                    Box {
                                        if (state.linkText.isEmpty()) Text(
                                            "粘贴链接或完整分享文案\n支持抖音、B站、小红书等",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        field()
                                    }
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.padding(top = 16.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.HighQuality, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                Text("自动选择可用最佳画质", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = { keyboard?.hide(); onDownload() },
                                enabled = state.linkText.isNotBlank() && !state.isStartingDownload,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                if (state.isStartingDownload) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                else Icon(Icons.Outlined.Download, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (state.isStartingDownload) "正在加入队列" else "下载视频", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    Row(Modifier.padding(top = 14.dp, bottom = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text("保存至 Download / 视频下载器", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("下载任务", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { savedOnly = !savedOnly }) {
                            Text(if (savedOnly) "查看全部" else "只看已保存")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (!savedOnly) state.runningTask?.let { task ->
                    item(key = "running-${task.id}") {
                        RunningTask(task, onCancel)
                        Spacer(Modifier.height(14.dp))
                    }
                }
                if (tasks.isEmpty() && (savedOnly || state.runningTask == null)) {
                    item(key = "empty") { EmptyState(savedOnly) }
                }
                items(tasks, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        onDeleteTask = onDeleteTask,
                        onOpen = { scope.launch { openMedia(context, task, onNotice) } },
                        onReuse = {
                            onLinkChange(task.sourceUrl)
                            scope.launch { scroll.animateScrollToItem(0) }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun RunningTask(task: DownloadTaskEntity, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val determinate = task.state == DownloadState.DOWNLOADING.name && task.progress > 0
    val publishing = task.state == DownloadState.PUBLISHING.name
    Surface(shape = RoundedCornerShape(18.dp), color = colors.primaryContainer) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (publishing) "正在保存到手机" else task.statusText, style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer, modifier = Modifier.weight(1f))
                if (!publishing) TextButton(onClick = onCancel) { Text("取消") }
            }
            Text(task.title, style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(18.dp))
            if (determinate) LinearProgressIndicator(
                progress = { task.progress.coerceIn(0f, 100f) / 100f },
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = colors.primary, trackColor = colors.primary.copy(alpha = 0.12f),
            ) else LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(5.dp),
                color = colors.primary, trackColor = colors.primary.copy(alpha = 0.12f),
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(
                        task.speedBytesPerSecond.takeIf { it > 0 && !publishing }?.let { "${humanBytes(it)}/s" },
                        task.etaSeconds.takeIf { it >= 0 && !publishing }?.let { "剩余 ${formatDuration(it)}" },
                    ).joinToString("  ").ifEmpty { if (publishing) "保存完成后即可打开文件" else "可继续添加其他链接" },
                    style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer, modifier = Modifier.weight(1f),
                )
                if (determinate) Text("${task.progress.coerceIn(0f, 100f).toInt()}%", style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
            }
            if (task.selectedLabel.contains("带水印源")) {
                Spacer(Modifier.height(12.dp))
                Text("仅找到带平台水印的源，将继续下载。", style = MaterialTheme.typography.bodySmall, color = colors.onPrimaryContainer)
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: DownloadTaskEntity,
    onDeleteTask: (DownloadTaskEntity, Boolean) -> Unit,
    onOpen: () -> Unit,
    onReuse: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val completed = task.state == DownloadState.COMPLETED.name
    val failed = task.state == DownloadState.FAILED.name
    Row(Modifier.fillMaxWidth().clickable(enabled = completed, onClickLabel = "打开文件", onClick = onOpen).padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(colors.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(if (task.isAudio) Icons.Outlined.AudioFile else Icons.Outlined.VideoFile, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
            if (!task.thumbnailUrl.isNullOrBlank()) AsyncImage(model = task.thumbnailUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(5.dp))
            Text(historySubtitle(task), style = MaterialTheme.typography.bodySmall, color = if (failed) colors.error else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, "任务操作：${task.title}", tint = colors.onSurfaceVariant) }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (completed) DropdownMenuItem(text = { Text("打开文件") }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) }, onClick = { menuOpen = false; onOpen() })
                DropdownMenuItem(text = { Text("重新填入链接") }, leadingIcon = { Icon(Icons.Outlined.Link, null) }, onClick = { menuOpen = false; onReuse() })
                if (failed) DropdownMenuItem(text = { Text("查看失败详情") }, leadingIcon = { Icon(Icons.Outlined.Info, null) }, onClick = { menuOpen = false; showDetails = true })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("仅删除记录") }, leadingIcon = { Icon(Icons.Outlined.History, null) }, onClick = { menuOpen = false; onDeleteTask(task, false) })
                DropdownMenuItem(text = { Text("删除记录和文件", color = colors.error) }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.error) }, onClick = { menuOpen = false; confirmDelete = true })
            }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        icon = { Icon(Icons.Outlined.DeleteOutline, null) },
        title = { Text("删除文件和记录？") },
        text = { Text("“${task.title}”的下载记录和本地文件将被删除，无法撤销。") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDeleteTask(task, true) }) { Text("删除", color = colors.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("保留") } },
    )
    if (showDetails) AlertDialog(
        onDismissRequest = { showDetails = false },
        title = { Text("下载未完成") },
        text = { Text(task.errorMessage ?: task.statusText) },
        confirmButton = { TextButton(onClick = { showDetails = false }) { Text("知道了") } },
    )
}

@Composable
private fun EmptyState(savedOnly: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(if (savedOnly) Icons.Outlined.FolderOpen else Icons.Outlined.Download, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Text(if (savedOnly) "还没有保存的视频" else "还没有下载任务", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Text(if (savedOnly) "完成的下载会显示在这里" else "粘贴上方链接，开始第一次下载", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun openDownloads(context: Context, notice: (String) -> Unit) {
    try {
        context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
    } catch (_: ActivityNotFoundException) {
        notice("请在文件管理器中打开 Download / 视频下载器。")
    }
}

private suspend fun openMedia(context: Context, task: DownloadTaskEntity, notice: (String) -> Unit) {
    val uri = task.outputUri?.let(Uri::parse)
    if (uri == null) {
        notice("文件地址不可用，请在系统下载目录中查找。")
        return
    }
    // Legacy media-scanner timeouts can produce file URIs, which cannot be granted
    // to other apps. The system Downloads app can open those legacy files.
    if (uri.scheme == "file") {
        openDownloads(context, notice)
        return
    }
    try {
        val available = withContext(Dispatchers.IO) {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
        }
        if (!available) {
            notice("文件已移动或删除，可以删除记录后重新下载。")
            return
        }
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, context.contentResolver.getType(uri) ?: if (task.isAudio) "audio/*" else "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    } catch (_: ActivityNotFoundException) {
        notice("没有可打开此文件的应用，请使用系统文件管理器。")
    } catch (_: IOException) {
        notice("文件已移动或删除，可以删除记录后重新下载。")
    } catch (_: SecurityException) {
        notice("无法读取此文件，请在系统下载目录中打开。")
    }
}

private fun historySubtitle(task: DownloadTaskEntity): String = when (task.state) {
    DownloadState.COMPLETED.name -> listOf("已保存", task.selectedLabel).filter { it.isNotBlank() }.joinToString("  ")
    DownloadState.FAILED.name -> task.errorMessage ?: "下载失败，请检查链接后重试"
    DownloadState.CANCELED.name -> "已取消"
    DownloadState.QUEUED.name -> "排队中"
    else -> task.statusText
}

private fun formatDuration(seconds: Long): String = if (seconds >= 3600) "%d:%02d:%02d".format(Locale.CHINA, seconds / 3600, seconds % 3600 / 60, seconds % 60)
else "%d:%02d".format(Locale.CHINA, seconds / 60, seconds % 60)

private fun humanBytes(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return String.format(Locale.CHINA, "%.1f %s", value, units[unit])
}

@Preview(name = "New download", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun EmptyScreenPreview() {
    VideoDownloaderTheme {
        VideoDownloaderScreen(DownloadUiState(), {}, {}, {}, {}, { _, _ -> }, {})
    }
}

@Preview(name = "Dark", showBackground = true, widthDp = 393, heightDp = 852, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DarkScreenPreview() = EmptyScreenPreview()
