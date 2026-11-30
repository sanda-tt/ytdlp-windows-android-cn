package cn.sandatt.ytdlpandroid.ui

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.sandatt.ytdlpandroid.data.DownloadState
import cn.sandatt.ytdlpandroid.data.DownloadTaskEntity
import java.util.Locale

@Composable
fun VideoDownloaderApp(
    viewModel: DownloadViewModel,
    onRequestDownload: () -> Unit,
) {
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
) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    Scaffold(
        snackbarHost = snackbarHost,
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(22.dp))
            Text("视频下载器", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "支持抖音、B站、小红书、快手等分享链接，自动选择画质",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = state.linkText,
                onValueChange = onLinkChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("视频或网页链接") },
                placeholder = { Text("粘贴视频链接或完整分享文案") },
                leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { clipboardText(context, clipboard)?.let(onLinkChange) }) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = "粘贴链接")
                    }
                },
                singleLine = false,
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onDownload,
                enabled = !state.isStartingDownload,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                if (state.isStartingDownload) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(10.dp))
                    Text("正在加入队列…")
                } else {
                    Icon(Icons.Outlined.Download, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("下载视频")
                }
            }

            Spacer(Modifier.height(20.dp))
            state.runningTask?.let { task ->
                RunningTaskCard(task = task, onCancel = onCancel)
                Spacer(Modifier.height(16.dp))
            }
            if (state.recentTasks.isNotEmpty()) {
                RecentTasks(state.recentTasks, onDeleteTask)
            } else if (state.runningTask == null) {
                EmptyState()
            }
        }
    }
}

@Composable
private fun RunningTaskCard(task: DownloadTaskEntity, onCancel: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("正在处理", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(task.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                TextButton(onClick = onCancel) {
                    Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("取消")
                }
            }
            Spacer(Modifier.height(12.dp))
            if (task.selectedLabel.contains("带水印源")) {
                Text("提示：仅找到带平台水印的源，继续下载。", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
            }
            LinearProgressIndicator(progress = { task.progress.coerceIn(0f, 100f) / 100f }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(task.statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("${task.progress.coerceIn(0f, 100f).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            if (task.speedBytesPerSecond > 0 || task.etaSeconds >= 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        task.speedBytesPerSecond.takeIf { it > 0 }?.let { "速度 ${humanBytes(it)}/s" },
                        task.etaSeconds.takeIf { it >= 0 }?.let { "剩余 ${formatDuration(it)}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun RecentTasks(
    tasks: List<DownloadTaskEntity>,
    onDeleteTask: (DownloadTaskEntity, Boolean) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(7.dp))
            Text("下载队列与最近下载", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "左滑删除记录和本地文件 · 右滑仅删除记录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        tasks.take(5).forEachIndexed { index, task ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwipeableTaskRow(task, onDeleteTask)
        }
    }
}

@Composable
private fun SwipeableTaskRow(
    task: DownloadTaskEntity,
    onDeleteTask: (DownloadTaskEntity, Boolean) -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val thresholdPx = with(density) { 84.dp.toPx() }
    var dragOffset by remember(task.id) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val background = when {
        dragOffset < 0f -> MaterialTheme.colorScheme.errorContainer
        dragOffset > 0f -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.background
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = if (dragOffset < 0f) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        if (dragOffset != 0f) {
            Text(
                if (dragOffset < 0f) "删文件" else "删记录",
                modifier = Modifier.padding(horizontal = 18.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (dragOffset < 0f) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { androidx.compose.ui.unit.IntOffset(dragOffset.toInt(), 0) }
                .pointerInput(task.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            dragOffset = (dragOffset + amount).coerceIn(-thresholdPx * 1.25f, thresholdPx * 1.25f)
                        },
                        onDragEnd = {
                            when {
                                dragOffset <= -thresholdPx -> onDeleteTask(task, true)
                                dragOffset >= thresholdPx -> onDeleteTask(task, false)
                            }
                            dragOffset = 0f
                        },
                        onDragCancel = { dragOffset = 0f },
                    )
                }
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(statusColor(task)), contentAlignment = Alignment.Center) {
                Icon(if (task.isAudio) Icons.Outlined.AudioFile else Icons.Outlined.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(historySubtitle(task), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (task.state == DownloadState.QUEUED.name) {
                Text("排队中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text("从浏览器或其他 App 复制链接后，粘贴到上方即可加入下载队列。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun clipboardText(context: Context, clipboard: ClipboardManager): String? {
    if (!clipboard.hasPrimaryClip()) return null
    val clip = clipboard.primaryClip ?: return null
    if (!clip.description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && !clip.description.hasMimeType("text/*")) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remaining = seconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(Locale.CHINA, hours, minutes, remaining) else "%d:%02d".format(Locale.CHINA, minutes, remaining)
}

private fun humanBytes(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return String.format(Locale.CHINA, "%.1f %s", value, units[unit])
}

private fun statusColor(task: DownloadTaskEntity): Color = when (task.state) {
    DownloadState.COMPLETED.name -> Color(0xFF078675)
    DownloadState.FAILED.name -> Color(0xFFBA1A1A)
    DownloadState.CANCELED.name -> Color(0xFF7B7780)
    else -> Color(0xFF5B5BD6)
}

private fun historySubtitle(task: DownloadTaskEntity): String = when (task.state) {
    DownloadState.COMPLETED.name -> "已保存 · ${task.selectedLabel}"
    DownloadState.FAILED.name -> task.errorMessage ?: "下载失败"
    DownloadState.CANCELED.name -> "已取消"
    else -> task.statusText
}
