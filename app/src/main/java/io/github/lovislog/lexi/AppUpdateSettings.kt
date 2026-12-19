package io.github.lovislog.lexi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun AppUpdateSettings(updates: AppUpdates) {
    val state by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    when (val update = state) {
        AppUpdateState.Idle, AppUpdateState.UpToDate, AppUpdateState.CheckFailed -> {
            when (update) {
                AppUpdateState.UpToDate -> Text(tr("已是最新版本。", "Lexi is up to date."))
                AppUpdateState.CheckFailed -> UpdateError(
                    tr("无法检查更新。请确认网络可连接 GitHub 后重试。",
                        "Couldn’t check for updates. Check your connection to GitHub and try again."),
                )
                else -> Unit
            }
            OutlinedButton(onClick = updates::check) { Text(tr("检查更新", "Check for updates")) }
        }
        AppUpdateState.Checking -> {
            Text(tr("正在检查更新…", "Checking for updates…"))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        is AppUpdateState.Available -> {
            val tag = update.release.tag
            SectionTitle(tr("发现新版 $tag", "New version $tag"))
            val notes = update.release.notes.trim()
            if (notes.isNotEmpty()) ReleaseNotes(notes)
            if (update.downloadFailed) {
                UpdateError(tr("下载失败或安装包校验未通过。可以重试。",
                    "The download or APK verification failed. You can try again."))
            }
            FlowRow {
                FilledTonalButton(onClick = updates::download) { Text(tr("下载更新", "Download update")) }
                TextButton(onClick = updates::dismiss) { Text(tr("稍后", "Later")) }
            }
        }
        is AppUpdateState.Downloading -> {
            val percent = update.percent
            Text(tr("正在下载更新 · $percent%", "Downloading update · $percent%"))
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = updates::cancelDownload) { Text(tr("取消下载", "Cancel download")) }
        }
        is AppUpdateState.Ready -> {
            Text(tr("已下载 ${update.release.tag}，可以安装。", "${update.release.tag} is ready to install."))
            when (update.installIssue) {
                UpdateInstallIssue.AllowSource -> Text(
                    tr("请在系统设置中允许 Lexi 安装应用，返回后再点「安装更新」。",
                        "Allow Lexi to install apps in Android settings, then return and tap Install update again."),
                    style = MaterialTheme.typography.bodySmall,
                )
                UpdateInstallIssue.InstallerUnavailable -> UpdateError(
                    tr("无法打开系统安装界面。", "Couldn’t open the Android installer."),
                )
                null -> Unit
            }
            FlowRow {
                FilledTonalButton(onClick = { updates.install(context) }) { Text(tr("安装更新", "Install update")) }
                TextButton(onClick = updates::dismiss) { Text(tr("稍后", "Later")) }
            }
        }
    }
}

private val NotesHeading = Regex("^#{1,6}\\s+(.+)$")
private val NotesBullet = Regex("^([-*+] |\\d+\\. )(.+)$")
private val NotesInline = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^]]+)]\\((https://[^)\\s]+)\\)")

@Composable
private fun ReleaseNotes(notes: String) {
    Column(
        Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        notes.lineSequence().map(String::trim).filter(String::isNotBlank).forEach { line ->
            val heading = NotesHeading.matchEntire(line)
            val bullet = NotesBullet.matchEntire(line)
            when {
                heading != null -> Text(releaseNoteText(heading.groupValues[1]),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                bullet != null -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val marker = bullet.groupValues[1].trim()
                    Text(if (marker.length == 1) "•" else marker, style = MaterialTheme.typography.bodySmall)
                    Text(releaseNoteText(bullet.groupValues[2]), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                }
                else -> Text(releaseNoteText(line), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun releaseNoteText(line: String) = buildAnnotatedString {
    var start = 0
    for (match in NotesInline.findAll(line)) {
        append(line.substring(start, match.range.first))
        val (_, strong, code, label, url) = match.groupValues
        when {
            strong.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(strong) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            else -> withLink(LinkAnnotation.Url(url)) { append(label) }
        }
        start = match.range.last + 1
    }
    append(line.substring(start))
}

@Composable
private fun UpdateError(message: String) {
    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
