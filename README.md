# Lexi

轻量的开源 Android 中英 AI 词典。接自己的 AI 接口，支持深度双语语境解析、划词与拍照查词、本机词库整理与可选 FSRS 复习。界面支持简体中文和英文。

官网：[lexi.lovismind.top](https://lexi.lovismind.top) · 反馈：[lexi@lovismind.top](mailto:lexi@lovismind.top)

## 下载与安装

- **版本**：v0.3.2（Android 8.0+）
- **下载**：[下载正式版 APK](https://github.com/Lovis-Log/Lexi/releases/download/v0.3.2/Lexi-v0.3.2.apk) · [发布说明与 SHA-256](https://github.com/Lovis-Log/Lexi/releases/tag/v0.3.2)
- **升级**：直接覆盖安装，保留本机词库、历史与复习进度；应用内可在 **设置 → 应用更新** 检查新版。

## 核心特点

- **接自己的 AI 接口**：支持 DeepSeek、OpenAI、Google Gemini 原生及兼容接口，密钥由 Android Keystore 加密直连，无账号、无中转。
- **全面双语解析**：先呈现核心释义与语境例句，再展开语法骨架、核心意象、高频搭配、近义词辨析、词源词根、中式英语避坑、中译英自然表达及整句拆解。
- **流式展示与后台并行**：核心释义优先流式到达，星标收藏与点词虚线零延迟出现；切走后后台自动查完落库；内置 6.6 万英文 + 1.6 万中文离线词表用于本地即时联想与拼写纠错。
- **顺手的查词与整理**：支持系统划词菜单「用 Lexi 查词」与拍照/相册框选识图；词库支持星标收藏、个人批注、原地长按多选与按日期折叠；支持 JSON 备份与 A4 PDF **实时预览（多色主题切换 + 双指缩放）导出**。
- **本地轻量、复习可选**：数据全留本机，可离线查看与复习；新装默认保持纯粹词典界面，可在 **设置 → 复习设置** 随时开启 FSRS-6 复习。

## 快速开始

1. 打开 **设置 → AI 接口**，填写 HTTPS 接口地址与 API Key，选择模型后点 **保存并测试**。
2. 在首页输入词句，或点 **＋** 补充语境、拍照/选图框选识字；在其他应用中选中文字后点 **用 Lexi 查词** 即可浮窗查词。
3. 点结果右上角星标收藏词句，点 **添加批注** 记录记忆点；可在 **设置 → 词库导出与备份** 备份 JSON 或预览导出 A4 PDF。

## 官网与本地构建

- **官网**：`website/` 目录由 Cloudflare Pages 直接静态部署至 [lexi.lovismind.top](https://lexi.lovismind.top)（Framework preset：`None`，Build output directory：`website`）。
- **构建**：需 JDK 17、Android SDK Platform 36 与 Build Tools 35.0.0。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
