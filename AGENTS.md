# Lexi Repository Engineering Guide (`AGENTS.md`)

Single source of truth for architecture invariants, UI/UX contracts, security boundaries, release verification, and self-evolving maintenance in `Lovis-Log/Lexi`.

Before making substantive edits, read this file and [docs/defect-ledger.md](docs/defect-ledger.md). For Android Compose Liquid Glass UI or website work, also apply the shared `lexi-ui` skill (`~/.agents/skills/lexi-ui/SKILL.md`).

---

## 1. Architecture Invariants (Do Not Break)

1. **Application-Scoped Parallel Lookup State Machine (`LookupTaskManager.kt`, `LexiModel.kt`)**
   - Keep the single `synchronized(tasks)` monitor for registration, removal, and summary publication; all network I/O, Room writes, and permit waits happen **outside** the monitor.
   - Maintain the 4-permit `Semaphore`, per-`LookupInput.identity` deduplication, lazy coroutine start + `invokeOnCompletion` cleanup, and detached-terminal background emission via `subscriptionCount == 0`.
   - Only publish `activeLookups` on task lifecycle phase changes (`start` / `Loading -> Streaming` / `finish`) — **never** on every 75 ms streaming preview token frame (prevents ~13 fps root `LexiApp` recomposition churn).
   - Never cancel background lookups when navigating away or exiting the Activity; in-flight lookups finish and persist to Room while the process stays alive.

2. **Transactional Persistence & Room Safety (`LexiRepository.kt`, `LexiDatabase.kt`)**
   - Multi-step writes (`remember`, `save`, `saveWithNote`, `rate`, delete/archive, JSON restore) stay inside `database.withTransaction`.
   - Keep `maintenanceLock`, 20 MB JSON backup limit, chunked SQLite `IN` queries (900 items), and sequential Room migrations.
   - `observeHistory()` displays the most recent 500 lookups; Home `RecentLookups` expands up to 30.

3. **Credential Security & Network Boundaries (`ProviderSettings.kt`, `LookupService.kt`, `AndroidManifest.xml`)**
   - API keys stay AES-GCM encrypted via Android Keystore inside `noBackupFilesDir` DataStore (`android:allowBackup="false"`, no cleartext traffic).
   - `ProviderConfig.toString()` omits keys; provider errors redact credentials (`Bearer`, `sk-`, `AIza`); endpoint URLs require HTTPS with redirects disabled. Supports OpenAI-compatible endpoints (DeepSeek, OpenAI, Gemini `/v1beta/openai`) and native Google Gemini REST/SSE (`/v1beta` with `x-goog-api-key`, never query-string keys).
   - Any UI coroutine calling `loadSavedApiKey()` MUST catch `Exception` (rethrowing `CancellationException`) because Keystore decryption failure throws `LookupFailure`.

4. **Bilingual Offline Lexicons & Bounded SymSpell (`SearchSuggestions.kt`, `tools/build_search_lexicon.py`)**
   - English lexicon (`app/src/main/assets/search-lexicon.tsv`, 66,303 entries) and Chinese lexicon (`app/src/main/assets/search-lexicon-zh.tsv`, 16,465 entries) load separately into `SearchDictionary(enWords, zhWords)` — never collapse into the 1-arg constructor.
   - Keep the SymSpell `deletes` index bounded by `SymSpellMaxRank` (25,000) and length `3..24` so 66k-word expansion never causes memory spikes on low-RAM devices.
   - Keep personal history/card matches ranked first while reserving 1 slot (`MaxSuggestions - 1`) for an exact dictionary match when absent from personal entries so 6 history prefixes can never shadow an exact dictionary word.

5. **Non-Recursive Liquid Glass Topology (`LiquidGlass.kt`, `LiquidSelector.kt`, `LexiApp.kt`)**
   - Strict acyclic layer graph: `ambientLayer` → `sceneLayer` → external floating dock / `Dialog`-based `LexiSheet` / `LexiGlassDialog`.
   - Page-internal floating chrome (`LibraryPage`, `HistoryPage` headers, toggles, search bars, bottom manage bars) MUST NEVER sample `backdrop.scene` (causes fatal HWUI native stack overflow on Android 17). Sample only the sibling `listLayer` recorded on `LazyColumn`.
   - Whenever `BlurredBackdrop` samples `customBackdrop` (`listLayer`), draw `backdrop.ambient` FIRST before `customBackdrop` so transparent `LazyColumn` padding never turns opaque black through the AGSL `alpha = 1.0` shader.
   - Keep top and bottom progressive blur fades symmetric (`Modifier.edgeListFadeMask` + `TopEdgeFadeOverlay` + `BottomEdgeFadeOverlay` with `-(position.value - listOrigin())` translation) across all scrollable pages (`LookupResult`, `LibraryPage`, `HistoryPage`, `SettingsPage`, `ReviewPage`, `PdfPreviewDialog`). When IME is visible, drop `bottomSolidHeight` to `0.dp` with a soft compact fade (`28.dp`, subtle translucent min alpha) so no dead whitespace appears above the keyboard. Float manage bottom bars inside the full-height `Box` — never as a `Column` sibling that hard-clips the list.

---

## 2. UI / UX Contracts (Single Source of Truth)

- **Zero `placeholder` & micro-copy clutter**: Every search box and text input omits placeholder text while preserving semantic `contentDescription` / `aria-label`; dialogs and photo cropper omit obvious explanatory subtitles (Apple HIG minimalism).
- **Library & History controls**:
  - Library uses ONE language toggle (`All | English | Chinese` — no Word/Phrase/Sentence bar), top-right `[🔍]` collapsible search circle + `[Manage]` Liquid Glass pill + permanently anchored `[⇵]` double-chevron collapse/expand circle (stays visible in manage mode too).
  - History uses clean title `History` / `历史`, top-right `[🔍]` collapsible search circle + `[Manage]` pill, and keeps the exact same flat row structure across normal and manage modes.
  - Both tapping `Manage` and long-pressing a card enter in-place manage mode with zero vertical list jump; `selectedIds` MUST NOT key `rememberSaveable(managing)` (clear via `LaunchedEffect(managing) { if (!managing) ... }` so long-press keeps `1 selected`).
  - Manage bottom bar uses a pure trash-can icon button (`TrashMark`, no text) for delete; when `reviewEnabled == false`, hide Pause/Resume buttons (showing only a compact centered glass delete pill) and hide the FSRS memory-state section in `LibraryDetail`.
- **Lookup Result, Detail Sheet & PDF Preview**:
  - `StreamingLookupCard` renders strictly by `queryType` (`zh_term` / `zh_sentence` / `en_sentence` / `word`), mirrors `LookupExplanation` 1:1 (including the top-right favorite star with instant pre-save during streaming and immediate dashed `InteractiveEnglishText` underlines), and stays on shimmer until `hasCoreContent` — Chinese terms never flash English word templates.
  - English word/phrase results merge definitions into a single top `核心释义` block (bold Chinese core meaning + crisp English nuance + inline example) followed by `核心意象` & `语法骨架`, deduplicated scene examples, companions, and deep folding sections (`LookupSchemaVersion = 9`, 100% backward-compatible with v1–v8 saved/cached entries).
  - Favorite toggle is a single SF Symbols–style rounded golden 5-pointed star in the card header ONLY; the bottom card is strictly for personal notes (auto-saving to library when a note is saved).
  - `LibraryDetail` places the Note pill (`添加批注`/`编辑批注`) directly in the `LexiSheet` header bar next to expand/close; `LexiSheet` defaults to pseudo-fullscreen (`initiallyExpanded = true`), uses `SOFT_INPUT_ADJUST_NOTHING` (no `.imePadding()`), and snaps on container-size changes so stacked modal dialogs never bounce the underlying sheet. Fresh installs default to `reviewEnabled = false` (pure dictionary 3-tab dock).
  - `AnimatedContent` routing snapshots (`PageContent`) carry `photoUri`/`cameraPath` directly instead of branching on external mutable state so outgoing transitions never collide on `SaveableStateProvider`.
  - PDF export (`Settings → 词库导出与备份 → 导出 PDF`) uses a `TriStateCheckbox` date-row picker (`PdfCardPickerSheet`), enlarged editorial A4 typography (`VocabularyPdf.kt`) with 4 selectable themes (`PdfColorTheme`: Blue / Violet / Mint / Ink, defaulting to current `Appearance.accent`), and opens `PdfPreviewDialog` with floating Liquid Glass color-dot switcher, pinch-to-zoom (`1.0×–3.5×`) + pan + double-tap zoom + high-DPI redraw before saving the previewed file.
  - Confirmation notices auto-dismiss in ~1.15 s; Back on Lookup Home exits directly with no confirmation dialog; Settings Back collapses all expanded accordions at once.
- **Physics & Geometry**:
  - `LookupOrb` center magnifying glass enforces `scaleX == scaleY` on every frame (never squashes horizontally/vertically).
  - `SelectorLens` uses separated slow lead/tail springs + underdamped `jellyImpulse` for fluid Liquid Glass glide.
  - `LexiGlassDialog` freezes IME bottom inset before closing to prevent bounce when dismissing with keyboard open.
- **Official Website (`website/`)**:
  - Deployed via Cloudflare Pages at `https://lexi.lovismind.top` (feedback: `lexi@lovismind.top`), strict CSP in `website/_headers` (no inline `<style>`/`<script>`).
  - Anti-plastic Apple craft only (neutral hardware & typography, zero glossy cartoon gradients, tasteful examples like `心照不宣 / tacit`, faithful v0.3.2 interactive phone demo defaulting to Review OFF / 3-tab dock).

---

## 3. Build, Release & Verification Gates

- **Package & Upgrade Trust Chain**: Release keeps `applicationIdSuffix = ".refactorcheck"` (matching `PUBLISHED_PACKAGE` in `AppUpdates.kt`). Releases require bumping `versionCode` & `versionName`, signing with the release key, publishing `Lexi-vX.Y.Z.apk` + SHA-256 on GitHub Releases tag `vX.Y.Z`.
- **CI vs Local Build**:
  - AGP `8.13.2` + `compileSdk = 36` uses Build Tools `35.0.0` by default (`.github/workflows/android.yml` runs on `main` pushes and PRs).
  - Local Windows machines with only Build Tools `36.0.0` pass `-I D:\Projects\Lexi\.local-tools\lexi-v020-publish.init.gradle` when invoking Gradle.
- **Required Checks Before Commit / Push**:
  1. `:app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleRelease` all green.
  2. When Android UI changes: sign, `adb install -r`, visually inspect real-device screenshots (using `adb shell screencap -p /sdcard/x.png; adb pull`, NEVER PowerShell `>`), and verify `adb logcat -d -b crash` is empty.
  3. When `website/` changes: `node --check` on all JS files + headless Chrome CDP emulation at `1440×900`, `390×844`, `360×800` (ZH & EN, light & dark) with 0 console errors, 0 CSP violations, and `scrollWidth <= innerWidth`.

---

## 4. Self-Evolution Loop (Defect Ledger Discipline)

Whenever a real bug, regression, or durable UX rule is discovered:
1. Identify the structural root cause (never patch symptoms blindly).
2. Add or update an automated unit test or repeatable verification gate whenever practical.
3. Update the single source of truth (`AGENTS.md`, `README.md`, `AboutLexi.kt`, or `~/.agents/skills/lexi-ui/` — replacing obsolete claims instead of duplicating).
4. Append a concise entry to [docs/defect-ledger.md](docs/defect-ledger.md) with root cause, fix, and prevention gate so the same class of bug cannot recur.
