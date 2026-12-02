package io.github.lovislog.lexi

import androidx.compose.runtime.Composable

@Composable
internal fun AboutLexi() {
    Note(tr("查词和翻译", "Lookup and translation"),
        tr("输入词句后，点放大镜或键盘的搜索键打开结果页。英文单词的常用释义显示在音标下方。点右侧「＋ → 补充上下文」可添加原句、场景或对象。点击结果中的虚下划线或同境表达可继续查词。查词首页的「最近查询」可打开最近 6 条记录。",
            "Enter a word or expression and tap the magnifier or the keyboard’s Search key. Common meanings for English words appear below the pronunciation. Tap + → Add context to include the source sentence, situation, or audience. Tap an underlined or related expression to look it up. Recent lookups shows the six latest entries."))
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
