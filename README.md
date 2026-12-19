# Lexi

Lexi 是一款 Android 英语词汇学习应用。它根据词句所在的语境提供双语解析，并把值得记住的词句加入复习。界面支持简体中文和英文。

## 下载与安装

当前版本为 **v0.2.8**，支持 Android 8.0 及以上版本。旧预览版只会检查预览更新。请从下方下载正式版 APK，直接覆盖安装，保留本机词库、查询历史和复习进度。请勿先卸载旧版。

[下载 APK](https://github.com/Lovis-Log/Lexi/releases/download/v0.2.8/Lexi-v0.2.8.apk) · [查看发布说明和 SHA-256 校验文件](https://github.com/Lovis-Log/Lexi/releases/tag/v0.2.8)

### 应用内更新

从 v0.2.8 起，打开 **设置 → 应用更新 → 检查更新** 即可检查正式版。发现新版时，可以查看发布说明，选择下载或稍后再说。下载完成后点 **安装更新**，在 Android 安装界面确认。首次使用时，系统可能要求允许 Lexi 安装应用。

发布新版时，提高 Gradle 中的 `versionCode` 和 `versionName`，继续使用已发布版本的包名与签名。运行 `./gradlew :app:assembleRelease` 后为 APK 签名，将 `Lexi-vX.Y.Z.apk` 和校验文件上传到标签为 `vX.Y.Z` 的正式 GitHub Release。应用从 Releases 读取发布说明、APK 和 GitHub 提供的 SHA-256 摘要。

## 开始使用

底栏正中的放大镜用于查词。开启复习时，左右两侧可进入历史、复习、词库和设置。隐藏复习后，可以在查词页展开「最近查询」并点「显示更多」查看完整历史。

1. 打开 **设置 → AI 接口**，填写兼容 Chat Completions 的 HTTPS 接口地址和 API Key。默认地址为 `https://api.deepseek.com`。可点 **获取模型** 后选择，也可手动输入模型 ID。点 **保存并测试** 验证模型能返回 JSON 后保存配置。
2. 在 **查词** 页输入单词、短语、句子或想用英文表达的中文。输入英文时，Lexi 会从本地词表、查询历史和词库提供候选。点候选直接查词，点右侧箭头可填入搜索框继续编辑。点放大镜或键盘搜索键提交当前输入。通过 **＋ → 补充上下文** 可以填入原句、场景或沟通对象。
3. 通过输入框右侧 **＋ → 拍照或从相册识字** 可以拍照或选图。在全屏中框选文字后点 **用 AI 识图**。照片查词使用 **AI 接口** 中的同一个模型，该模型需支持图片输入。
4. 点 **加入词库** 保存词句，再点一次可移出。中文词条的候选表达会保存为一张卡。词库可按语言和类型筛选，在 **管理** 中可多选、暂停、恢复或删除卡片。**设置 → 复习设置** 可显示或隐藏复习入口，并在开启时调整每日上限。复习题面混合认读与表达。选 **忘了** 或 **模糊** 会在本轮再次看到卡片，选 **掌握** 才计入今日已复习。FSRS-6 根据评分安排下次复习。
5. 在支持 Android 文本处理菜单的应用里，可选中文字并点 **用 Lexi 查词**。关闭查询窗口后即可回到原应用。

本地词表负责输入联想和拼写建议，完整查询结果由 AI 按词句类型生成。英文单词和短语的常用释义紧跟音标，中文词条会列出英文候选、英美音标和用法区别。置信度高的拼写错误会自动改查，可一键回查原文。英文整句保留输入原文，有适用的拼写提示时会和解析一起展示。点击结果里的候选、同境表达或虚下划线可继续查询。

使用 Android 的返回手势或按键回到上一处查询或页面。搜索框为空时，「最近查询」默认折叠，点击即可展开。在查词首页继续返回时，Lexi 会询问是否退出。通过 **设置 → 外观设置 → 阅读字号** 可为查词结果和词库详情选择小、中、大三档，复习翻转卡片使用固定字号。

## 数据与备份

词库、查询历史和复习进度保存在本机，API Key 由 Android Keystore 保护。新查询的文字、补充语境和主动提交的框选图片会发送给所配置的 AI 接口。重复查询可使用本地缓存，已保存的词句支持离线复习。

在 **设置 → 词库导出与备份** 中可以导出包含词库和复习进度的 JSON 备份，或导出按中英文和类型分组的 A4 PDF。PDF 包含双语释义、场景例句和同境表达。导入 JSON 会添加缺失的卡片并保留已有卡片。

## 反馈与建议

欢迎发邮件到 [aspiration653@gmail.com](mailto:aspiration653@gmail.com)。在 **设置 → 关于 Lexi** 中可复制反馈邮箱或 [GitHub 仓库地址](https://github.com/Lovis-Log/Lexi)。

## 官网

打开 `website/index.html` 可预览 Lexi 介绍页。页面按浏览器宽度切换电脑端和手机端。

Cloudflare Pages 连接本仓库后，使用以下构建设置。

| 设置 | 值 |
| --- | --- |
| Framework preset | None |
| Root directory | 仓库根目录 |
| Build command | 留空 |
| Build output directory | website |

APK 由 GitHub Releases 提供。发布新版本后，同步更新官网的版本、APK 直链和下载二维码。

## 本地构建

需要 JDK 17、Android SDK Platform 36 和 Android SDK Build Tools 35.0.0。可用 Android Studio 打开项目，也可在仓库根目录运行 Gradle Wrapper。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows PowerShell 使用以下命令。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。
