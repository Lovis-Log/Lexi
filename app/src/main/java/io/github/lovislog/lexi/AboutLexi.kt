package io.github.lovislog.lexi

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val WebsiteUrl = "https://lexi.lovismind.top"
private const val RepositoryUrl = "https://github.com/Lovis-Log/Lexi"
private const val FeedbackEmail = "lexi@lovismind.top"

@Composable
internal fun AboutLexi() {
    CopyableContact(
        title = tr("官方网站", "Website"),
        value = WebsiteUrl,
        copyLabel = tr("复制官网地址", "Copy website URL"),
        openUrl = WebsiteUrl,
    )
    CopyableContact(
        title = tr("项目仓库", "GitHub repository"),
        value = RepositoryUrl,
        copyLabel = tr("复制仓库地址", "Copy repository URL"),
        openUrl = RepositoryUrl,
    )
    CopyableContact(
        title = tr("反馈与建议", "Feedback"),
        value = FeedbackEmail,
        copyLabel = tr("复制反馈邮箱", "Copy feedback email"),
        description = tr("欢迎通过邮件反馈问题或建议。", "Send questions or suggestions anytime."),
    )
    Note(
        tr("查词与并行", "Lookup & parallel queries"),
        tr(
            "中英文离线词表提供本地联想；提交后流式渐进展示结果，离开查词页时查询在后台继续并自动写入缓存与历史，支持并行查词。点击星标可一键收藏，底部可直接添加个人批注。",
            "Offline English and Chinese lexicons provide instant suggestions. Lookups stream smoothly and continue in the background if you navigate away, supporting parallel queries. Tap the star to save, or add a personal note at the bottom.",
        ),
    )
    Note(
        tr("拍照取词", "Photo lookup"),
        tr(
            "点击「＋ → 拍照或从相册识字」，在弹窗选择拍照或相册图片后框选提交。照片查词复用当前 AI 接口配置（需模型支持图像输入）。",
            "Tap + → Read text from a photo, pick camera or album in the popup, then crop and submit using your configured AI model.",
        ),
    )
    Note(
        tr("词库与复习", "Library & review"),
        tr(
            "词库支持按中英文筛选、展开搜索与顶部双箭头一键折叠；点「管理」或长按词卡可原地多选管理，词卡详情顶栏可直接添加批注。开启复习后使用 FSRS-6 安排复习，关闭时保持纯粹词典界面。",
            "Filter by language, search, or fold date groups from the library header; tap Manage or long-press cards for in-place selection, and add notes right from the detail sheet header. Optional FSRS-6 review can be toggled anytime in Settings.",
        ),
    )
    Note(
        tr("数据与隐私", "Data & privacy"),
        tr(
            "词库、历史与复习进度全部保存在本机，API Key 由 Android Keystore 加密保护，请求直连你配置的 DeepSeek、OpenAI、Google Gemini 或兼容接口。可在设置中导出 JSON 备份，或实时预览（支持多色主题切换与双指缩放）并导出 A4 PDF。",
            "Library, history, and review progress stay on your device. Your API key is protected by Android Keystore and requests go directly to your configured DeepSeek, OpenAI, Google Gemini, or compatible endpoint. Export JSON backups or preview (with color themes and pinch-to-zoom) and export A4 PDFs anytime.",
        ),
    )
}

@Composable
private fun CopyableContact(
    title: String,
    value: String,
    copyLabel: String,
    description: String? = null,
    openUrl: String? = null,
) {
    val context = LocalContext.current
    val copied = tr("已复制", "Copied")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (openUrl != null) {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(openUrl)))
                        }
                    },
                ) { Text(tr("打开", "Open")) }
            }
            TextButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(title, value))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.semantics { contentDescription = copyLabel },
            ) {
                Text(tr("复制", "Copy"))
            }
        }
    }
}
