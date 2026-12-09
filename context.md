# Daymark — Full Repository Context

Offline-first Android personal organizer with an opt-in AI tool surface (in-app assistant, MCP server, bridge provider) and a separate floating companion app. No cloud sync, telemetry or analytics.

---

## 1. Repository & Build Overview

| Property | `:app` (Daymark) | `:floating-ai-companion` |
|---|---|---|
| Package / Namespace | `com.daymark.app` (`+ .debug` suffix in debug) | `com.daymark.companion` |
| Version | `2.0.0` (code 2) | `0.1.0` (code 1) |
| SDKs | `minSdk = 29`, `targetSdk = 35`, `compileSdk = 35` | `minSdk = 29`, `targetSdk = 35`, `compileSdk = 35` |
| Toolchain | AGP `8.7.3`, Kotlin `2.0.21`, JDK 17, `desugar_jdk_libs:2.1.4` | AGP `8.7.3`, Kotlin `2.0.21`, JDK 17 |
| UI Stack | Jetpack Compose + Material 3 (BOM `2024.12.01`) | Android Views (`WindowManager` overlays, `GradientDrawable`) |
| Persistence | Room `2.6.1` (schema v3, exported to `app/schemas/`) + `SharedPreferences` | `SharedPreferences` + Android Keystore AES-GCM for secrets (`org.json`) |
| Release build | R8 + resource shrinking, signed with `daymark-release.jks`; fails without it | R8 + resource shrinking, same keystore; unsigned APK without it |

### Common Gradle Commands (Windows: `.\gradlew.bat`, Unix/CI: `./gradlew`)
```powershell
.\gradlew.bat :app:assembleDebug :floating-ai-companion:assembleDebug
.\gradlew.bat testDebugUnitTest                         # both modules' JVM tests (what CI runs)
.\gradlew.bat :app:connectedDebugAndroidTest            # instrumented; reinstalls the app (wipes data + token)
.\gradlew.bat :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
```
- **Release builds** need `daymark-release.jks` at the repo root and `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` env vars. Both modules use the same key so the strict-security signature checks pass.
- **CI (`.github/workflows/build.yml`)** runs `testDebugUnitTest`, `assembleDebug`, then `assembleRelease` with a throwaway key, on pushes/PRs to `main`/`master`.
- `.gitignore` excludes build outputs, keystores and credential files, `local.properties`, local model files (`*.gguf`), IDE folders and `.claude/`. `.gitattributes` keeps the repo LF (`gradlew` LF, `*.bat` CRLF) and marks fonts/audio/images as binary.

---

## 2. Main App Architecture (`app/src/main/java/com/daymark/app`)

### Entry & Dependency Injection
- `DaymarkApplication.kt`: manual container lazily owning `database`, `repository` and the single shared `toolRegistry`. Seeds defaults and calls `ReminderScheduler.rescheduleAll()` on startup.
- `MainActivity.kt`: single `ComponentActivity` with splash screen (`Theme.Daymark.Splash`), edge-to-edge UI, notification deep links, and `onStart` resume of `McpBridgeService` when MCP is enabled.

### Data Layer (`data/`)
- `Entities.kt` & `DaymarkDatabase.kt`: Room database `version = 3`, migrations `MIGRATION_1_2`, `MIGRATION_2_3`. Tables:
  - Planning: `tasks`, `subtasks`, `recurrence_rules`, `events`, `deadlines`, `goals`, `milestones`, `projects`, `courses`, `course_modules`, `notes`
  - Tagging & tracking: `tags`, `task_tag_cross_ref`, `note_tag_cross_ref`, `task_completions`, `goal_activities`
  - Config & alerts: `reminders`, `user_preferences`, `dashboard_configuration`, `notification_sounds`, `notification_channel_configuration`, `backup_metadata`
- `DaymarkRepository.kt`: the only write path. Multi-record saves are transactional (`saveTaskWithSubtasks`, `saveProjectWithMilestones`, `saveCourseWithModules`). Deletes return snapshots used by `restore*` for Undo.
- `BackupManager.kt`: JSON export/import of organizer data; never includes `AiIntegrationConfig`.
- `AiIntegrationConfig.kt` (`AiIntegrationConfigStore`): `StateFlow`-backed prefs (`daymark_ai_integration`):
  - Fields: `mcpEnabled`, `mcpAllowLan`, `mcpPort`, `mcpBearerToken`, `localLlmEnabled`, `companionAccessEnabled`, `strictBridgeSecurity` (default **true**), `llmBaseUrl`, `llmModelName`.
  - Token: 32 random bytes from `SecureRandom`, compared in constant time (`tokenMatches`).
  - URL validation: HTTPS, or HTTP on loopback only.
- `AppearancePreferencesStore.kt`: `DesignStyle` (Calm Studio, Editorial Paper, Crisp Minimal) and `FontChoice` (match style, Figtree, Plus Jakarta Sans, Newsreader & Figtree, Inter Studio, System Sans).

### Domain Layer (`domain/`) — pure, unit-tested
- `RecurrenceEngine.kt`: virtual occurrence projection (daily, weekdays, weekly masks, monthly anchor-day clamping, custom) with end-date/count limits; completions keyed on `(seriesId, occurrenceDateEpochDay)`.
- `ReminderPlanner.kt`, `QuickCaptureParser.kt`, `CompletionInsights.kt`, `focus/PomodoroRules.kt`, `assistant/` (planner context for assistants).

### Notifications & Alarms (`notifications/`)
- `ReminderScheduler.kt`: process-wide `Mutex`-guarded `rescheduleAll()` using exact alarms.
- `ReminderReceiver.kt`, `NotificationActionReceiver.kt`, `NotificationChannels.kt`, `NotificationSoundImporter.kt` (9 bundled `.wav` tones).
- `RescheduleReceiver.kt`: exported for `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`, `DATE_CHANGED`, `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`; ignores any other action so other apps can't trigger rescheduling.

### Shared AI Tool Surface (`ai/tools/`)
`DaymarkToolRegistry` (single instance at `DaymarkApplication.toolRegistry`; never construct per call, since its create-dedupe mutex and pending-confirmation store must be shared) assembles **41 tools**:

| Area | Tools |
|---|---|
| Overview (`OverviewTools`) | `get_overview` (includes `dueNext7Days`), `search_all` |
| Tasks (`TaskTools`) | `add_task` (lenient: unknown project/goal/course links are skipped with `warnings`), `update_task`, `list_tasks`, `get_task`, `complete_task`, `uncomplete_task`, `add_subtask`, `complete_subtask`, `delete_task`, `add_reminder` |
| Schedule (`ScheduleTools`) | `get_agenda`, `add_event`, `update_event`, `delete_event`, `add_deadline`, `update_deadline`, `complete_deadline`, `delete_deadline`, `list_deadlines` |
| Notes (`NoteTools`) | `search_notes`, `create_note`, `update_note`, `delete_note` |
| Planning (`PlanningTools`) | `list_goals`, `add_goal`, `update_goal`, `update_goal_progress`, `delete_goal`, `list_projects`, `add_project`, `update_project`, `delete_project`, `list_courses`, `add_course`, `update_course`, `delete_course` |
| Safety | `confirm_action`, `cancel_action` (user-only, `UserOnlyTools`), `undo_last_action` |

- `ToolArgs.kt`: lenient argument parsing and id-or-title resolution.
- `ToolContext.kt`: resolvers (including `resolveLinkOrSkip`) and JSON builders.
- `PendingActionStore.kt`: holds confirmations for 10 minutes, single use.
- Destructive tools and FUTURE/ALL series edits return `CONFIRMATION_REQUIRED` + `confirmationId`. Front ends must hide `confirm_action`/`cancel_action` from models and call them only from a user tap.
- Assistant prompt rules: `ai/DaymarkAssistantRules.kt` (the companion keeps a copy in `CompanionLlmClient.ASSISTANT_RULES`).

### Front ends (all opt-in, off by default, none start on boot)
- **In-app assistant** (`ai/LocalLlmClient.kt` + `ui/sheets/AiCommandSheet.kt`):
  - Calls an OpenAI-compatible `/v1` endpoint and runs the tool loop with Confirm/Cancel/Undo cards.
  - Strips `<think>` blocks.
- **MCP server** (`notifications/McpBridgeService.kt` + Android-free `McpRequestHandler.kt`): `specialUse` foreground service, JSON-RPC over `POST /mcp` (default `127.0.0.1:8765`; LAN opt-in).
  - Protocol versions `2025-06-18` and `2025-03-26` (negotiated).
  - Requests: bearer token required; `Origin` must be loopback; `OPTIONS` answered before auth; batches rejected with `-32600`; `GET` gets 405.
  - Limits: 1 MB body, 8 concurrent connections, 10 s socket timeout.
- **Bridge provider** (`notifications/DaymarkAiBridgeProvider.kt`): exported `ContentProvider` at `${applicationId}.aibridge`. Each call is checked in this order:
  1. "Companion app access" (`companionAccessEnabled`) must be on.
  2. **Strict security** (`strictBridgeSecurity`, Settings → Security): the caller must be `com.daymark.companion` signed with Daymark's key, otherwise `UNTRUSTED_CALLER`.
  3. Bearer token check.
  4. `tools/list`, `daymark/appearance` (from `ui/theme/AppearanceSnapshot`), or a tool call. Calls run on binder threads under a 20 s timeout.

### UI Layer (`ui/`)
- `DaymarkViewModel.kt`: central `StateFlow` state holder; mutations go through a safe-launch helper with Undo snackbars.
- `DaymarkApp.kt`: root `Scaffold`, bottom navigation (`Home`, `Schedule`, `Tasks`, `Notes`, `More`), FAB, `BackHandler` stack, sheet orchestration.
- `screens/`:
  - Home: customizable dashboard.
  - Schedule: `Day`, `3 days`, `Week`, `Month`, `Agenda`.
  - Tasks: Focus, Today, Upcoming, Overdue, Anytime, Completed, All.
  - Notes and Focus (Pomodoro, 15 to 90 min, ambient audio).
  - `MoreScreens.kt`: Goals, Projects, Courses, Deadlines, Insights.
  - `SettingsScreen.kt`:
    - Appearance: mode, 10 accents + Dynamic, design style, font.
    - Notifications and sounds, dashboard order, backup.
    - **Agent integrations** (MCP), **AI assistant & companion access**, **Security**.
- `sheets/`: `CreationSheets.kt` (editors, quick capture), `SearchSheet.kt`, `AiCommandSheet.kt`.
- `components/`, `theme/` (`DaymarkTheme.kt`, `Motion.kt`, `AppearanceSnapshot.kt`).
- Fonts: Figtree, Plus Jakarta Sans, Newsreader, Inter (`res/font/`).

### Brand assets (`res/`)
- Launcher: cream background with a rising half-sun, horizon and checked bookmark (`ic_launcher_background`/`_foreground`/`_monochrome`, adaptive `mipmap-anydpi-v26`).
- Splash icon `ic_daymark_splash` has a `drawable-night` variant.
- In-app mark `ic_daymark_mark`; notification silhouette `ic_stat_daymark`.

---

## 3. Floating AI Companion (`floating-ai-companion/src/main/java/com/daymark/companion`)

Standalone APK (`com.daymark.companion`), no Room/Compose:
- **`MainActivity.kt`**: the settings screen. Cards, top to bottom:
  - Appearance: style picker, **Match Daymark** default.
  - When minimized: bubble/edge strip, side, start minimized.
  - Model: Local vs API key, endpoint, model ID, encrypted API key, compact local tools.
  - Connect Daymark: bearer token.
  - **Security**: Strict security switch and custom provider authority.

  Then Start/Save/Stop buttons, plus *Test model* / *Test Daymark* diagnostics. Launcher shortcut in `res/xml/shortcuts.xml`.
- **`FloatingAssistantService.kt`**: `specialUse` foreground service that owns the overlay windows.
  - Modes: CHAT (`ChatPanel`), draggable BUBBLE, thin EDGE strip (`OverlayViews.kt`).
  - Collapsing: outside-tap collapse (`FLAG_WATCH_OUTSIDE_TOUCH`); drag to the bottom to dismiss.
  - Status: unread dot and busy ring.
  - Notification actions: Open chat / Settings / Stop.
  - Window math lives in the pure `OverlayGeometry`; idle style and position persist in `OverlayPreferences`.
- **`CompanionLlmClient.kt`**: OpenAI-compatible tool loop.
  - Limits: `MAX_TOOL_ROUNDS = 6`, history capped at 8 turns, 2 MB response cap.
  - Prompt: kept stable (the current time goes in the user message as a context line) so local servers can cache the prefix.
  - LOCAL mode sends only `COMPACT_LOCAL_TOOLS` (16) unless turned off; Qwen-style `</think>` stripping.
  - Repeated identical failures stop with `REPEATED_FAILURE`.
  - Timeouts: 120 s hosted, 300 s local.
  - Redirects are not followed while strict security is on.
- **`DaymarkBridgeClient.kt`**: calls Daymark's provider. Use `DaymarkBridgeClient.forConfig(context, config)`.
  - Strict security on: only `com.daymark.app` / `com.daymark.app.debug` with a matching signature.
  - Strict security off: any Daymark build, or a third-party authority made visible via the `com.daymark.companion.action.BRIDGE_PROVIDER` `<queries>` intent.
- **`CompanionPreferences.kt`**: `CompanionConfig` (`strictSecurity` defaults to true, `customProviderAuthority`).
  - Validation: model URL (loopback for LOCAL, HTTPS or loopback for API) and authority format.
  - Secrets: `SecretBox` encrypts them with an Android Keystore AES-GCM key; they're excluded from backups.
- **`CompanionPalette.kt` / `DaymarkAppearance.kt`**: styles (`MATCH_DAYMARK`, Auto paper, Warm light, Charcoal, Calm light). Match Daymark caches Daymark's `daymark/appearance` snapshot and scales radii.
- Brand assets: cream adaptive launcher with a gold-to-teal orb, sparkle and orbit ring (`ic_launcher_*`), bubble face `ic_companion_orb`, notification silhouette `ic_stat_companion`.

---

## 4. Security & Privacy Rules
- `network_security_config.xml` in both modules disables cleartext HTTP except `localhost`, `127.0.0.1`, `::1`.
- Never commit `daymark-release.jks`, `*.keystore`, `local.properties`, bearer tokens, API keys or model files.
- Keep everything opt-in: MCP, in-app assistant and companion access stay off until the user enables them; nothing starts on boot.
- Keep **Strict security** defaulting to on in both apps.
- Never log tokens or API keys. Never add `confirm_action`/`cancel_action` to what a model can call.
- Setup guides for Hermes, OpenClaw, on-phone llama.cpp and third-party bridge apps: `docs/connecting-agents.md`.

---

## 5. Automated Test Suites

### `:app` JVM unit tests (`app/src/test/java/com/daymark/app`) — 46 tests
- `ai/tools/PendingActionStoreTest.kt` (4), `ai/tools/ResolveByIdOrTitleTest.kt` (6), `ai/tools/ToolArgsTest.kt` (6)
- `data/AiIntegrationConfigTest.kt` (2)
- `domain/assistant/AssistantContextBuilderTest.kt` (2), `domain/CompletionInsightsTest.kt` (1), `domain/QuickCaptureParserTest.kt` (6), `domain/RecurrenceEngineTest.kt` (10), `domain/ReminderPlannerTest.kt` (4)
- `notifications/McpRequestHandlerTest.kt` (5)

### `:app` instrumented tests (`app/src/androidTest/java/com/daymark/app`) — 23 tests
- `ai/tools/ToolRegistryTest.kt` (12): end-to-end registry against in-memory Room, including confirm/undo, lenient links and concurrent reminder dedupe
- `data/DaymarkDatabaseTest.kt` (9): CRUD, transactions, migrations
- `ui/DaymarkNavigationTest.kt` (2): Compose navigation smoke tests

### `:floating-ai-companion` JVM unit tests (`floating-ai-companion/src/test/java/com/daymark/companion`) — 29 tests
- `CompanionLlmClientTest.kt` (9)
- `CompanionPreferencesTest.kt` (4): includes authority validation and strict-by-default
- `LocalModelBehaviourTest.kt` (5): against a fake local OpenAI server
- `OverlayGeometryTest.kt` (8)
- `ToolDebugSummaryTest.kt` (3)
