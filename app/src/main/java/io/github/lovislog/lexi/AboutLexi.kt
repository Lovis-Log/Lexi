package io.github.lovislog.lexi

import android.content.ClipData
import android.content.ClipboardManager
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

private const val RepositoryUrl = "https://github.com/Lovis-Log/Lexi"
private const val FeedbackEmail = "aspiration653@gmail.com"

@Composable
internal fun AboutLexi() {
    CopyableContact(
        tr("项目仓库", "GitHub repository"), RepositoryUrl,
        tr("复制仓库地址", "Copy repository URL"),
    )
    CopyableContact(
        tr("反馈与建议", "Feedback and suggestions"), FeedbackEmail,
        tr("复制反馈邮箱", "Copy feedback email"),
        tr("有任何反馈或建议，欢迎发邮件联系我。", "Email me with feedback or suggestions."),
    )
    Note(tr("查词和翻译", "Lookup and translation"),
        tr("输入文字后会出现本地候选。点候选正文直接查词，点右侧箭头填入搜索框。也可点放大镜或键盘的搜索键提交输入。英文单词和短语的常用释义显示在音标下方。点「＋ → 补充上下文」可添加原句、场景或对象。点击结果中的虚下划线或同境表达可继续查词。空输入时可手动展开「最近查询」。",
            "Suggestions appear as you type. Tap a suggestion to look it up, or tap its arrow to fill the search box. The magnifier or keyboard Search key submits your text. Common meanings for English words and phrases appear below the pronunciation. Use + → Add context to include the source sentence, situation, or audience. Tap an underlined or related expression to look it up. Expand Recent lookups to see your history."))
    Note(tr("照片查词", "Photo lookup"),
        tr("点搜索框右侧「＋ → 拍照或从相册识字」，选取图片后框出目标文字。点「用 AI 识图」会提交框内图像。照片和文字查词共用「AI 接口」中配置的模型，识图需要模型支持图片输入。",
            "Tap + → Read text from a photo, choose or take a photo, and select the text area. Tap Analyze with AI to submit the crop. Text and photo lookups use the same model in AI endpoint settings. Photo lookup requires a model that accepts images."))
    Note(tr("词库管理", "Managing your library"),
        tr("结果页的「加入词库」可保存词句，再点一次可移出。词库可按语言和类型筛选。点「管理」选择卡片后，可以批量暂停、恢复复习或删除。",
            "Save entries from the result page and tap the saved button again to remove them. Filter your library by language and type. Tap Manage to select cards and pause, resume, or delete them in bulk."))
    Note(tr("复习设置", "Review settings"),
        tr("在「设置 → 复习设置」中可显示或隐藏复习入口，开启时可调整每日复习词数上限。复习混合认读和表达题面。翻面核对后，「忘了」和「模糊」会让卡片在本轮再次出现，「掌握」计入今日已复习。FSRS 根据评分安排下次复习。",
            "Show or hide the Review tab in Settings → Review settings. When enabled, you can adjust the daily limit. Sessions mix recognition and expression prompts. Flip a card to check your answer. Forgot and Unsure bring it back during the session, and Got it counts as completed. FSRS schedules the next review."))
    Note(tr("CEFR 难度 · A1 到 C2", "CEFR difficulty · A1 to C2"),
        tr("A1 入门，A2 基础，B1 中级，B2 中高级，C1 高级，C2 熟练。以 B1 为例，通常能理解熟悉场景中的清晰表达，并应对多数日常交流。词条上的级别是模型对用法难度的估计。",
            "A1 is beginner, A2 elementary, B1 intermediate, B2 upper intermediate, C1 advanced, and C2 proficient. At B1, learners typically grasp the main points of clear language on familiar topics. An entry's level is the model's estimate of usage difficulty."))
    Note(tr("音标、词性和频率", "Phonetics, part of speech, and frequency"),
        tr("US 是美式音标，UK 是英式音标。n. 表示名词，v. 表示动词，adj. 表示形容词，adv. 表示副词。Very common 表示高频，Common 表示常见，Academic 表示偏学术用语。",
            "US and UK mark American and British IPA. n. means noun, v. verb, adj. adjective, and adv. adverb. Very common and Common describe everyday frequency. Academic marks usage typical of academic contexts."))
    Note(tr("本机数据与备份", "Local data and backups"),
        tr("词库、复习记录和查询历史保存在本机，API Key 由 Android Keystore 保护。新查询的文字、语境和主动提交的框选图会发送给所配置的接口。设置中可导出备份 JSON 或可打印 PDF。",
            "Your library, review progress, and history are stored on this device, and Android Keystore protects the API key. New queries, context, and image crops you submit go to the configured endpoint. Export a JSON backup or a printable PDF in Settings."))
}

@Composable
private fun CopyableContact(title: String, value: String, copyLabel: String, description: String? = null) {
    val context = LocalContext.current
    val copied = tr("已复制", "Copied")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        if (description != null) Text(description, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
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
