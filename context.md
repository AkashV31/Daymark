# Daymark — Full Repository Context

Offline-first Android personal organizer with an opt-in local/hosted AI tool bridge and a separate floating Android companion app. Zero cloud sync, telemetry, or analytics.

---

## 1. Repository & Build Overview

| Property | `:app` (Daymark) | `:floating-ai-companion` |
|---|---|---|
| Package / Namespace | `com.daymark.app` (`+ .debug` suffix in debug) | `com.daymark.companion` |
| SDKs | `minSdk = 29`, `targetSdk = 35`, `compileSdk = 35` | `minSdk = 29`, `targetSdk = 35`, `compileSdk = 35` |
| Toolchain | AGP `8.7.3`, Kotlin `2.0.21`, JDK 17, `desugar_jdk_libs:2.1.4` | AGP `8.7.3`, Kotlin `2.0.21`, JDK 17 |
| UI Stack | Jetpack Compose + Material 3 (BOM `2024.12.01`) | Android Framework Views (`Activity`, `WindowManager`, `GradientDrawable`) |
| Persistence | Room `2.6.1` (SQLite, `exportSchema = true`, schema v3) + `SharedPreferences` | `SharedPreferences` + Android Keystore AES encryption (`org.json`) |

### Common Gradle Commands (Windows: `.\gradlew.bat`, Unix/CI: `./gradlew`)
```powershell
.\gradlew.bat :app:assembleDebug :floating-ai-companion:assembleDebug
.\gradlew.bat :app:testDebugUnitTest :floating-ai-companion:testDebugUnitTest
.\gradlew.bat :app:lintDebug :floating-ai-companion:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest
```
- **Release builds (`assembleRelease`)** require `daymark-release.jks` at repo root and env vars `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (`app/build.gradle.kts`). Release enables R8 minification and resource shrinking (`app/proguard-rules.pro`).
- **CI (`.github/workflows/build.yml`)** runs `testDebugUnitTest`, `assembleDebug`, and `assembleRelease` (with an ephemeral key) on pushes/PRs to `main`/`master`.

---

## 2. Main App Architecture (`app/src/main/java/com/daymark/app`)

### Entry & Dependency Injection
- `DaymarkApplication.kt`: Manual singleton container lazily owning `database` (`DaymarkDatabase`) and `repository` (`DaymarkRepository`). Initializes default preferences/dashboard/sounds and calls `ReminderScheduler.rescheduleAll()` on startup.
- `MainActivity.kt`: Single `ComponentActivity` with splash screen (`Theme.Daymark.Splash`), edge-to-edge UI, `DaymarkViewModel.Factory`, and deep-link routing from reminder notification taps (`ReminderReceiver.EXTRA_OWNER_TYPE` / `EXTRA_OWNER_ID`).

### Data Layer (`data/`)
- `Entities.kt` & `DaymarkDatabase.kt`: Room database (`version = 3`, schemas in `app/schemas/`, migrations `MIGRATION_1_2` and `MIGRATION_2_3`). Tables:
  - Planning: `tasks`, `subtasks`, `recurrence_rules`, `events`, `deadlines`, `goals`, `milestones`, `projects`, `courses`, `course_modules`, `notes`
  - Tagging & Tracking: `tags`, `task_tag_cross_ref`, `note_tag_cross_ref`, `task_completions`, `goal_activities`
  - Config & Alerts: `reminders`, `user_preferences`, `dashboard_configuration`, `notification_sounds`, `notification_channel_configuration`, `backup_metadata`
- `DaymarkRepository.kt`: Single write gateway. Multi-entity operations run inside Room transactions (`saveTaskWithSubtasks`, `saveProjectWithMilestones`, `saveCourseWithModules`). Deletions return undo snapshots consumed by `DaymarkViewModel`. Triggers `ReminderScheduler` refresh on schedule/reminder mutations and resets `lastDeliveredAtMillis`/`snoozedUntilMillis` when rolling recurring reminders forward.
- `BackupManager.kt`: Full JSON export/import of organizer data (explicitly excludes `AiIntegrationConfig` credentials).
- `AiIntegrationConfig.kt` (`AiIntegrationConfigStore`): `StateFlow`-backed `SharedPreferences` (`daymark_ai_integration`) holding MCP bridge & local/hosted LLM settings, bearer token generation/constant-time verification (`tokenMatches`), and URL validation (HTTPS or loopback HTTP only).
- `AppearancePreferencesStore.kt`: `StateFlow`-backed `SharedPreferences` (`daymark_appearance_style`) storing `DesignStyle` (`CALM_STUDIO` / `CLASSIC`, `EDITORIAL_PAPER` / `EDITORIAL`, `CRISP_MINIMAL` / `MINIMAL`) and `FontChoice` (`STYLE_DEFAULT` / `AUTO`, `PLUS_JAKARTA` / `JAKARTA`, `EDITORIAL_SERIF`, `INTER_STUDIO` / `INTER`, `CLASSIC_SYSTEM` / `SYSTEM`).

### Domain Layer (`domain/`)
Pure Kotlin unit-tested logic:
- `RecurrenceEngine.kt`: Deterministic virtual occurrence projection (`DAILY`, `WEEKDAYS`, `WEEKLY` weekday bitmasks, `MONTHLY` anchor-day clamping, `CUSTOM`) with end-date/count limits. Recurring occurrences are projected dynamically rather than materialized upfront; completions key on `(seriesId, occurrenceDateEpochDay)`.
- `ReminderPlanner.kt`: Resolves `AlarmManager` trigger instants for tasks, events, and deadlines across timezones.
- `QuickCaptureParser.kt`: Offline natural-language parser (relative dates, times, `!priority`, `#category` tags).
- `CompletionInsights.kt`: Weekly completion metrics (`lastSevenDays`).
- `focus/PomodoroRules.kt`: Pomodoro interval state transitions (`FOCUS`, `SHORT_BREAK`, `LONG_BREAK`) and duration clamping.
- `assistant/AssistantContext.kt` & `AssistantProvider.kt`: Builds structured planner context (`AssistantContextBuilder`) for optional assistant providers.

### Notifications & Alarms (`notifications/`)
- `ReminderScheduler.kt`: Process-wide `Mutex`-guarded `rescheduleAll()` using `AlarmManager.setExactAndAllowWhileIdle()`.
- `ReminderReceiver.kt` & `NotificationActionReceiver.kt`: Builds alert notifications with Complete / Snooze (10m) actions and custom sound support (`NotificationChannels.kt`, `NotificationSoundImporter.kt`, 9 `.wav` sounds in `res/raw/`).
- `RescheduleReceiver.kt`: Restores alarms on `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`, `DATE_CHANGED`, and `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`.

### Shared AI Tool Surface & Bridges (`notifications/` & `ai/`)
All three AI integrations execute against one shared tool registry (`DaymarkToolRegistry.kt`) exposing 9 canonical tools:
1. `add_task`
2. `complete_task`
3. `list_tasks`
4. `add_reminder`
5. `get_agenda`
6. `search_notes`
7. `create_note`
8. `list_deadlines`
9. `update_goal_progress`

Front ends (all opt-in and off by default; none start on boot):
- **In-app AI (`ai/LocalLlmClient.kt` + `ui/sheets/AiCommandSheet.kt`)**: Calls an OpenAI-compatible `/v1` endpoint (HTTPS or loopback HTTP), loops tool calls via `DaymarkToolRegistry`, preserves `extra_content` (`thought_signature`), strips `<think>` blocks, supports cancellation, and renders a collapsible `ToolDebugGroupCard`.
- **MCP Server (`notifications/McpBridgeService.kt` + `McpRequestHandler.kt`)**: `specialUse` foreground service serving JSON-RPC `2025-03-26` on `POST /mcp` (default `127.0.0.1:8765`, optional LAN toggle, bearer-token auth).
- **Bridge Provider (`notifications/DaymarkAiBridgeProvider.kt`)**: Exported `ContentProvider` at `${applicationId}.aibridge` exposing `tools/list` and tool execution with bearer-token verification when `localLlmEnabled` is active.

### UI Layer (`ui/`)
- `DaymarkViewModel.kt`: Centralized reactive `StateFlow` container wrapping repository calls with Undo snackbar feedback.
- `DaymarkApp.kt`: Root `Scaffold`, bottom `NavigationBar` (`Home`, `Schedule`, `Tasks`, `Notes`, `More`), conditional `+` FAB (hidden on `Focus`, `Settings`, `Insights`, `More Hub`), `BackHandler` stack, and sheet orchestration.
- `screens/`:
  - `HomeScreen.kt`: Masthead with `Ask AI` & `Search` header actions, customizable `DashboardWidgets` (`TodayProgressCard`, `NextUpCard`, `Needs attention`, `Today's tasks`, `Deadlines`, `Goals`, `Courses`, `Recent notes`, `Insights`).
  - `ScheduleScreen.kt`: `Day`, `3 days`, `Week`, `Month`, `Agenda` views with virtual recurrence expansion (`MAX_EXPANSION = 180`).
  - `TasksScreen.kt`: Filter ledger (`Focus`, `Today`, `Upcoming`, `Overdue`, `Anytime`, `Completed`, `All`).
  - `NotesScreen.kt`: Pinned + recent searchable notes.
  - `FocusScreen.kt`: Watch-dial Pomodoro timer (`15m`/`25m`/`45m`/`60m`/`90m` + `-`/`+` 5m steps), task linking, and `FocusAudioController` ambient sound playback.
  - `MoreScreens.kt`: `MoreHubScreen`, `GoalsScreen`, `ProjectsScreen`, `CoursesScreen`, `DeadlinesScreen`, `InsightsScreen`.
  - `SettingsScreen.kt`: **Design & Appearance** (`DesignStylePreviewTile`, `FontChoice` live specimens, mode bar, 10 accent palettes + Dynamic), notifications/sounds, dashboard widget order, JSON backup/restore, and MCP / AI bridge settings.
- `sheets/`: `CreationSheets.kt` (all editors + `QuickCaptureSheet` + `AddActionSheet`), `SearchSheet.kt`, `AiCommandSheet.kt`.
- `components/DaymarkComponents.kt` & `theme/DaymarkTheme.kt` / `Motion.kt`: Shared design tokens (`LocalDaymarkDesign`), bundled `Plus Jakarta Sans`, `Newsreader`, and `Inter` variable font families (`res/font/`), `SoftCard`, `ScreenHeader`, `TaskRow`, `ProgressRing`, `EmptyState`.

---

## 3. Floating AI Companion (`floating-ai-companion/src/main/java/com/daymark/companion`)

Standalone APK (`com.daymark.companion`) with zero Room/Compose dependencies (`minSdk = 29`):
- **Setup & Launcher Shortcut (`MainActivity.kt`, `res/xml/shortcuts.xml`)**: Launcher shortcut (`ACTION_START_ASSISTANT`), appearance selector, Local Loopback vs Hosted API mode switcher, encrypted secret entry, `Test model` / `Test Daymark` diagnostics, and `POST_NOTIFICATIONS` + `SYSTEM_ALERT_WINDOW` permission flow.
- **Theme & Fonts (`CompanionPalette.kt`)**: Shared `CompanionThemeStyle` (`AUTO_PAPER`, `WARM_LIGHT`, `WARM_DARK`, `CALM_STUDIO`), hairline `GradientDrawable` builders, and `CompanionTypefaces` loading `res/font/newsreader.ttf` + `res/font/plus_jakarta_sans.ttf`.
- **Overlay Service (`FloatingAssistantService.kt`)**: `specialUse` foreground `WindowManager` overlay with drag bounds clamping (`OverlayGeometry`), IME resize handling (`fitAboveIme`), 1-tap starter prompt chips, in-flight `Cancel`, `Clear`, and collapsible `ToolDebugGroup` (`ToolDebugSummary`).
- **Model Client (`CompanionLlmClient.kt`)**: Generation-scoped cancellation (`CompanionCancelledException`), OpenAI-compatible tool-call loop, array error parsing, `<think>` stripping, and fenced `<tool_call>` fallback parsing.
- **Bridge Client & Secrets (`DaymarkBridgeClient.kt`, `CompanionPreferences.kt`)**: Resolves `com.daymark.app.aibridge` or `com.daymark.app.debug.aibridge` via `PackageManager` (`<queries>` declared in manifest); encrypts API key & Daymark bearer token with Android Keystore (`daymark_companion_secrets`, excluded from backups via `backup_rules.xml` / `data_extraction_rules.xml`).

---

## 4. Security & Privacy Rules
- `network_security_config.xml` in both modules disables cleartext HTTP (`cleartextTrafficPermitted="false"`) except explicit loopback hosts (`localhost`, `127.0.0.1`, `::1`).
- Never commit `daymark-release.jks`, `*.keystore`, `local.properties`, bearer tokens, or API keys.
- Preserve opt-in behavior: MCP server and local/companion AI access stay off unless explicitly enabled by the user.

---

## 5. Automated Test Suites

### `:app` JVM Unit Tests (`app/src/test/java/com/daymark/app`) — 25 tests
- `data/AiIntegrationConfigTest.kt` (2 tests)
- `domain/assistant/AssistantContextBuilderTest.kt` (2 tests)
- `domain/CompletionInsightsTest.kt` (1 test)
- `domain/QuickCaptureParserTest.kt` (6 tests)
- `domain/RecurrenceEngineTest.kt` (10 tests)
- `domain/ReminderPlannerTest.kt` (4 tests)

### `:app` Instrumented Tests (`app/src/androidTest/java/com/daymark/app`)
- `data/DaymarkDatabaseTest.kt` (Room CRUD, transactions, recurring reminders reset, migrations)
- `ui/DaymarkNavigationTest.kt` (Compose navigation smoke tests)

### `:floating-ai-companion` JVM Unit Tests (`floating-ai-companion/src/test/java/com/daymark/companion`) — 14 tests
- `CompanionLlmClientTest.kt` (6 tests)
- `CompanionPreferencesTest.kt` (2 tests)
- `OverlayGeometryTest.kt` (3 tests)
- `ToolDebugSummaryTest.kt` (3 tests)
