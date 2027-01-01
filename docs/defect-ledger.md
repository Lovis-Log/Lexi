# Lexi Defect Ledger（Bug 台账与防复发门禁）

本台账记录 Lexi 迭代中实际定位并修复的架构、渲染、交互、安全与工具链缺陷。每次新建任务或改动相关模块前先对照核查；每次修复新缺陷后按 `AGENTS.md` 第 4 节闭环追加新条目。

---

## A. Android 渲染、液态玻璃与动效

| ID | 现象 | 根因 | 修复方案 | 永久防线 / 验收门禁 |
| --- | --- | --- | --- | --- |
| **L-01** | Android 17（API 37）进入词库或历史页瞬间 Native 崩溃（`libhwui.so computeTransformImpl` 栈溢出） | 页内顶部模糊层在 `sceneLayer.record` 内部反过来采样外层 `backdrop.scene`，构成 RenderNode 自引用死循环 | 页内 `LazyColumn` 用同级 `listLayer = rememberGraphicsLayer()` 独立录制，页内悬浮玻璃与模糊遮罩只采样 `listLayer` | 严禁页内任何组件把 `useSceneBackdrop` 设为 `true`；仅根级外置 Dock / `Dialog` 采样 `scene`；真机进词库/历史 + `logcat -b crash` 必检 |
| **L-02** | 词库顶部 toggle bar、折叠圆钮与历史搜索框变成浑浊深灰色 | `listLayer` 顶部为给悬浮头让位存在透明 padding `(0,0,0,0)`；`LiquidGlassAgsl` 强制输出 `alpha = 1.0` 将透明区变纯黑 `#000000`，与 58% 白色 chrome 混成泥灰 | `LiquidGlass.kt` `BlurredBackdrop` 在 `customBackdrop != null` 时先以 `translate(-pos.x, -pos.y)` 绘制无环同级 `backdrop.ambient`，再叠加 `customBackdrop` | 凡传 `customBackdrop` 的玻璃控件必带 `ambientFallback`；真机截屏检查空滚动区上方玻璃亮度须与底部 Dock 一致 |
| **L-03** | 词库与历史页状态栏正下方出现一条突兀的水平分界线 | `TopEdgeFadeOverlay` 在 `statusBarsPadding()` 下方绘制了 92% 不透明 `#F5F5F7` 纯色渐变块，截断了上方淡紫云雾背景 | 列表本身加 `Modifier.edgeListFadeMask`（`BlendMode.DstIn`），`TopEdgeFadeOverlay` 去掉全部纯色填充只保留 `listLayer` 纯光学模糊并做上下双端羽化 | 顶/底渐进虚化严禁叠加不透明或半透明纯色矩形；真机浅/深色截屏目检状态栏下方零横线 |
| **L-04** | 词库与历史页进入管理态时，列表底端卡片被管理栏拦腰硬裁切，与顶部渐进虚化不一致 | 底部管理栏放在 `Column` 中与 `Box(weight(1f))` 并列，压缩了 `LazyColumn` 高度并硬裁剪 | 管理底栏移入全高 `Box` 底部悬浮（`Alignment.BottomCenter`），`LazyColumn` 保持全高并复用单 pass `edgeListFadeMask` + 按 `-(position.value - listOrigin())` 平移的 `BottomEdgeFadeOverlay` | 任何悬浮底栏都必须在列表容器内部覆盖叠加；管理态真机截屏核验上下边缘对称渐隐 |
| **L-05** | 底部导航正中放大镜图标在按压或切回查词时视觉变扁 | `LookupOrb` 中 `width`/`height` 使用不同缩放值与不同弹簧刚度，且 `orbBounce` 对 X/Y 反向施加 `+13% / -9%` 挤压 | `LookupOrb` 统一为单一等比 `pressScale` 与等比呼吸脉冲，强制每帧 `scaleX == scaleY` | 所有正圆图标按钮（尤其是含圆形几何体的放大镜）禁止非等比缩放 |
| **L-06** | 一键折叠/展开双箭头图标看起来像 `×` 关闭按钮 | `FoldToggleMark` 上下尖角纵向贴得太近（`0.42` 与 `0.58`）且夹角接近 45° | 改用 `20.dp` 画布 + `Path` 圆角连接，压平夹角至 ~31° 并将中心间距拉开到 `0.34..0.66` | 图标变更必须看真机截屏 1:1 辨识，确认无歧义 |
| **L-23** | 液态玻璃底栏/小按钮边缘泛白发雾、滑动液滴边缘出现明显彩虹色边、按钮样式不统一 | 旧 AGSL 写死 `8.5.dp` 厚倒角且直边法线为零、`+0.54` 强白高光配 70% 不透明填充；初版滑动液滴 `dispersion` 过大导致文字边缘出现明显彩色分离；管理底栏玻璃壳内嵌套 M3 实心胶囊 | 改为解析 SDF 连续法线 + 自适应薄倒角 + 纯净无色差折射（`dispersion = 0`）+ 双层 `activeItemsLayer` 实色显色透镜；统一全应用为轻盈液态玻璃按钮体系与单层半透微红删除胶囊 | AGSL 严禁对小尺寸按钮用固定大 bevel 或强 RGB 色散；深/浅色滑动中截屏实测确认零彩边、零雾边 |

---

## B. 交互状态、生命周期与流式渲染

| ID | 现象 | 根因 | 修复方案 | 永久防线 / 验收门禁 |
| --- | --- | --- | --- | --- |
| **L-07** | 长按词卡进入管理态后顶部显示 `0 selected` 而非 `1 selected` | `selectedIds` 用了 `rememberSaveable(managing)`，触发 `onManage(true)` 后 key 变化瞬间把刚写入的 `card.id` 重置为空 | 去掉 `(managing)` key，改为 `LaunchedEffect(managing) { if (!managing) selectedIds = arrayListOf() }` | 严禁把需要在状态切换瞬间预填充的列表以该切换标志作为 `rememberSaveable` key；真机长按实测必验 `已选 1` |
| **L-08** | 长按或点击管理切换生硬、列表整体跳动 | 词库在管理态隐藏顶部筛选栏导致 `headerHeightDp` 瞬降 100dp；历史页在管理态突然把平铺列表替换成日期分组列表；勾选框无动画瞬现 | 保持两页列表结构与筛选栏稳定，`headerHeightDp` 用 `animateDpAsState`，复选框用 `expandHorizontally + fadeIn` 滑入，顶栏用 `AnimatedContent` 过渡 | 进入/退出管理态对比前后两帧截图，同条目纵坐标位移应为 0 px |
| **L-09** | 添加批注输入文字后点取消，弹窗随键盘收起上下弹跳 | 关闭弹窗时键盘收起导致 `imePadding()` 动态缩小，与弹窗退场动画叠加产生回弹 | `LexiGlassDialog` 关闭前先冻结当前 `imeBottomPx` 并用固定 spacer 锁定位置，再收键盘播退场动画 | 含输入焦点的弹窗关闭流程必须先冻结 IME inset 再 `keyboard?.hide()` |
| **L-10** | 中文词（如「多管闲事」）流式查询时闪现「原型 / 美英音标框 / 常用释义」随后突变成候选卡 | 流式解析器仅按正则片段抓字段，未按 `queryType` 路由且核心字段未齐前就退出骨架屏 | 引入基于栈的状态机部分 JSON 解析器，精准推断 `zh_term` 并隔离嵌套例句；`StreamingLookupCard` 严格按 `queryType` 分支且核心结构未到前保持微光骨架 | `StreamingAndParallelLookupTest` 逐字符前缀断言中文词不泄漏 `lemma`/英文模板 |
| **L-11** | AI 接口输入框退格时跳光标；API Key 掩码全选覆盖输入少于 12 字符被清空 | 双向同步直接重写字符串丢失光标；`usingSavedMask` 仅靠 `edited.length < 12` 判断退格，误伤全选后首字覆盖或短密钥粘贴 | 接口地址与密钥均改用 `TextFieldValue` 维护选区；掩码编辑改为先剔除 `'•'`，仅当结果为空且长度变短时视作清空，否则保留新文本 | 凡带掩码哨兵的密码框必须同时测「退格清空」「全选敲单字」「粘贴短密钥」三条路径 |
| **L-12** | 查词结果页点「重试」丢弃了用户在结果搜索框里改过的词；结果页再查丢失返回栈 | `onRetry` 调了外层旧 `query/context` 的 `runLookup()`；结果页 `onSearch` 未 `rememberLocation` | `onRetry` 改用 `LookupInput(resultQuery, resultContext)`；结果页 `onSearch` 先 `rememberLocation(location())` | 区分主页 `query` 与结果页 `resultQuery`，结果页动作统一读 `resultQuery/resultContext` |
| **L-19** | 照片取词框选页点击返回或系统手势退回时直接闪退退出整个 App（`IllegalArgumentException: Key 0:X was used multiple times`） | `PageContent` 只存 `photo: Boolean` 而分支读取外层可变 `cropPhotoUri != null`；退回把 `cropPhotoUri` 置空瞬间，`AnimatedContent` 退场帧与进场帧同时落入 `SaveableStateProvider(shown.stateKey)` 触发重复键崩溃 | 将 `photoUri: Uri?` 与 `cameraPath: String?` 存入 `PageContent`，退场帧维持在 `PhotoLookup` 分支不再落空，且 `active = shown == content` | `AnimatedContent` 内部路由分支严禁依赖外部会提前变为空的 mutableState，必须全部消费 `shown` 快照字段；真机退回实测 + `logcat -b crash` 必检 |
| **L-20** | 在词库详情半屏打开「添加批注」输入文字后取消或返回，底层半屏剧烈上下乱跳 | `LexiSheet` 的 `BoxWithConstraints` 挂了 `.imePadding()` 且默认窗口受 IME 缩放，键盘起落每帧改变 `maxHeight` 并反复重启欠阻尼弹簧 `settled.animateTo(target, 0.73f)` | 非输入型 `LexiSheet` 去掉 `.imePadding()` 并对窗口设 `SOFT_INPUT_ADJUST_NOTHING`；仅在 `expanded` 切换时播弹簧，容器尺寸变化只 `snapTo` | 承载叠加输入弹窗的底层 Sheet 绝不能消费 IME 高度或对 `maxHeight` 播回弹弹簧 |
| **L-21** | 词库/历史搜索弹出键盘时键盘上方出现大块纯白留白；查词结果页顶部「返回」下方无渐进虚化直接硬裁切 | 键盘弹起时 `imePadding()` 顶在键盘上缘，但 `bottomChromeHeight` 仍按隐藏在键盘后的 `dockBottom` 抹空 ~100dp 列表；查词结果页仍用 `Column { Header; weight(1f).verticalScroll }` 硬裁切 | 键盘可见时 `bottomSolidHeight` 归 `0.dp` 仅留 `28.dp` 半透渐进模糊（可隐约见下方条目）；查词结果/设置/复习页统一改全高 `Box` + `listLayer` + 上下渐进虚化 | 所有可滚动主页面统一采用无环 `listLayer` 全高叠层与 IME 感知底边虚化，严禁 `weight(1f)` 兄弟硬裁切 |
| **L-24** | 查词流式阶段五角星和虚线延迟出现，且英文释义上下重复、中文查词与句子生成大量未渲染废字段拖慢响应 | `StreamingLookupCard` 缺五角星且词头用纯 `Text`、`InteractiveEnglishText` 在流式每帧把 `layout` 清空为 `null`；Prompt 强制输出未展示的 `usage_note_en` / `scene_companions.phonetic,relation_zh` / `zh_term.definitions`，且把标签排在释义前 | 流式卡片与完成卡片共用 1:1 统一头部（即现可点预收藏五角星 + 同款交互虚线）、保留最近 `TextLayoutResult`、合并「常用释义/双语释义」为顶部单一 `核心释义` 并去重例句、Schema 升至 v9（100% 兼容旧 v1–v8 词卡）并前置核心释义与删废字段 | 流式与完成态头部结构必须 1:1 对齐；`LookupTest` 断言无死字段且核心字段前置 |

---

## C. 安全、内存、并发与持久化

| ID | 现象 | 根因 | 修复方案 | 永久防线 / 验收门禁 |
| --- | --- | --- | --- | --- |
| **L-13** | 点击小眼睛查看已保存 API Key 时，若 Keystore 密文损坏或不可解密导致 App 崩溃 | `SettingsScreen.kt` 协程调用 `loadSavedApiKey()` 未加 `try/catch`，底层 `ProviderSettings.readKey()` 会抛 `LookupFailure` | 捕获 `Exception`（重抛 `CancellationException`）并通过 `showNotice` 温和提示，不再未捕获崩溃 | 任何触达 Android Keystore / 文件 I/O 的 UI 协程必须有显式异常边界 |
| **L-14** | 对 `>1600px` 照片做全幅框选提交 AI 识图时，Compose 下一次重绘因 recycled bitmap 崩溃 | 不可变原图全幅裁剪时 `Bitmap.createBitmap(...)` 可能直接返回原 `bitmap` 引用，随后无条件执行 `cropped.recycle()` | 改为 `if (scaled !== cropped && cropped !== bitmap) cropped.recycle()` | 所有派生 Bitmap 回收前必须同时排除与原展示 Bitmap 的引用相等（`!== bitmap`） |
| **L-15** | 扩充英文词表至 66,303 条后，输入生僻前缀触发 SymSpell 索引构建造成高内存峰值 | `deletes` 对全部 66k 词条生成 2 步删字键（百万级条目）并常驻内存；此外 6 条历史前缀匹配会挤掉精确词典词条 | `deletes` 限定为 `rank <= 25_000` 且长度 `3..24` 的常用词；个人历史仍优先，但在存在精确词典命中时预留 1 个席位（最多占 `MaxSuggestions - 1`） | 词库扩容后必须评估二级内存索引上界并在 `SearchSuggestionsTest` 回归 |
| **L-16** | 流式输出期间根级 `LexiApp` 以 ~13 fps 全树高频重组；应用更新取消重下存在竞态 | `LookupTaskManager` 每次 75ms 预览回调都调用 `publish()` 刷新全局 `activeLookups`；`AppUpdates` 取消旧下载时未校验 `downloadJob === currentJob` | `LookupTaskManager` 仅在阶段跃迁（`Loading -> Streaming`）与起止时 `publish()`；`AppUpdates` 捕获当前 `currentJob` 比对后再回写状态 | 高频流只推送给单任务 `task.flow`，不广播到根级列表流；可取消任务须带实例/代际校验 |
| **L-22** | 接入 Google Gemini 原生 API 时，旧凭据脱敏正则漏脱无分隔符的 `AIzaSy...` 密钥 | 旧正则 `(?:Bearer\s+\|sk\|AIza)[-_][A-Za-z0-9_.*-]+` 强制要求 `AIza` 后紧跟 `-`/`_`，而 Google API Key 直接以 `AIzaSy` 开头 | 改为 `(?:Bearer\s+\|sk[-_]\|AIza)[A-Za-z0-9_.*-]+` 并以请求头 `x-goog-api-key` 传参（严禁拼 URL query） | `ProviderApiTest` 单元测试固定断言 `AIzaSy...` 报错脱敏与原生 Gemini 请求不落入 query string |

---

## D. 官网工艺、文档同步与工具链坑

| ID | 现象 | 根因 | 修复方案 | 永久防线 / 验收门禁 |
| --- | --- | --- | --- | --- |
| **L-17** | 官网文案过长、带廉价蓝渐变塑料感；`README.md` / `AboutLexi.kt` / PDF 导出文案与实机功能漂移 | 初期官网过度堆砌解释小字与发光渐变 Canvas；UI 快速迭代后未同步回写文档（底部星标、退出弹窗、类型筛选、FSRS-6 标签） | 官网重做为克制无塑料感钛金属机框 + 177 字自然人话文案（示例词改「心照不宣 / `tacit`」）；同步统一 `README.md`、`AboutLexi.kt`、`VocabularyPdf.kt` 与 `AGENTS.md` | 任何界面功能增删须在同一任务内同步更新 `README.md`、`AboutLexi.kt` 与官网演示 |
| **L-18** | Windows 工具链三连坑：PowerShell `>` 写坏 PNG、Node `execFileSync` 阻塞同进程 HTTP 死锁、`--window-size=390,844` 受 DPI/最小窗宽失真 | PowerShell 5.1 重定向强制转 UTF-16LE；Node 单线程同步执行子进程导致本地静态服务器无法响应；Windows 桌面 Chrome 限制窗口最小宽度 | 截屏统一用 `adb shell screencap -p /sdcard/x.png; adb pull`；本地验收脚本一律用异步 `spawn`/`execFile` + CDP `Emulation.setDeviceMetricsOverride` | 写入 `lexi-ui` 验收清单，严禁在 Windows 验收脚本中复发这三类误用 |
