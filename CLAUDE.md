# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Daymark is an offline-first Android personal organizer (Kotlin 2.0, Jetpack Compose/Material 3, Room, coroutines/StateFlow, kotlinx.serialization). minSdk 29, targetSdk 35, JDK 17, `java.time` via core library desugaring. Two Gradle modules:

- `:app` — Daymark itself (`com.daymark.app`; debug builds use the `.debug` applicationId suffix).
- `:floating-ai-companion` — a separate app (`com.daymark.companion`) providing a system-wide floating assistant overlay that talks to Daymark through its content provider.

## Commands

On Windows use `.\gradlew.bat`; elsewhere `./gradlew`.

```powershell
.\gradlew.bat :app:assembleDebug :floating-ai-companion:assembleDebug   # build both debug APKs
.\gradlew.bat testDebugUnitTest                                           # JVM unit tests (what CI runs)
.\gradlew.bat :app:testDebugUnitTest --tests "com.daymark.app.domain.RecurrenceEngineTest"            # one class
.\gradlew.bat :app:testDebugUnitTest --tests "com.daymark.app.domain.RecurrenceEngineTest.someMethod" # one test
.\gradlew.bat :app:connectedDebugAndroidTest                              # instrumented tests (device/emulator needed)
```

- Connected tests reinstall Daymark, which wipes its data and regenerates the bridge token (the companion then gets UNAUTHORIZED until the token is re-copied). Add `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to keep the app installed afterwards.

- Release builds (`assembleRelease`) of `:app` fail unless `daymark-release.jks` exists at the repo root **and** `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` env vars are set (enforced in `app/build.gradle.kts`); `:floating-ai-companion` signs with the same key when available. Both use R8 minify + resource shrinking, so reflection/serialization changes may need `proguard-rules.pro` updates. Never commit the keystore, credentials or local model files (`.gitignore` covers them).
- CI (`.github/workflows/build.yml`) runs `testDebugUnitTest`, `assembleDebug`, then `assembleRelease` with a throwaway key.
- No lint/format tooling is configured.

## Architecture (`app/src/main/java/com/daymark/app`)

**Manual DI.** `DaymarkApplication` lazily owns the single `DaymarkDatabase` and `DaymarkRepository`; everything else (ViewModel, receivers, services, the content provider, the tool registry) reaches them via `context.applicationContext as DaymarkApplication`. On startup it seeds defaults and calls `ReminderScheduler.rescheduleAll()`.

**Data layer (`data/`).** `Entities.kt` holds all Room entities; `DaymarkDatabase.kt` holds DAOs and migrations. The schema is at version 3 with exported schemas in `app/schemas/` — any entity change requires bumping the version, adding a `MIGRATION_x_y` to `addMigrations(...)`, and committing the new schema JSON; `androidTest/.../DaymarkDatabaseTest.kt` covers migrations. `DaymarkRepository` is the only write path: multi-record saves are transactional (`saveTaskWithSubtasks`, `saveProjectWithMilestones`, `saveCourseWithModules`) and deletes return snapshots that `restore*` functions use for Undo. `BackupManager` does JSON export/import; integration credentials (`AiIntegrationConfig`) are deliberately excluded from backups.

**Domain (`domain/`).** Pure, unit-tested logic: `RecurrenceEngine` (virtual occurrence projection; recurring tasks are not materialized per occurrence — completions are keyed by `(seriesId, occurrenceDateEpochDay)`, and edits can target this/future/all occurrences), `ReminderPlanner`, `QuickCaptureParser` (offline natural-language capture like `tomorrow 5pm !high #tag`), `CompletionInsights`, `focus/PomodoroRules`, `assistant/` (context building for the AI assistant).

**Reminders (`notifications/`).** `ReminderScheduler` computes alarms from the repository and sets exact `AlarmManager` alarms; `rescheduleAll()` is guarded by a process-wide `Mutex` and is called after most data changes, on app start, and from `RescheduleReceiver` (boot/time/timezone changes; it is exported, so it ignores any action it isn't registered for). `ReminderReceiver` posts notifications; `NotificationActionReceiver` handles complete/snooze actions. `rescheduleAll()` is also the hook that refreshes the Glance home-screen widget (`widget/DaymarkWidget`) and re-syncs the optional daily brief alarms (`DailyBrief.kt`), so new code that changes planner data outside the ViewModel should call it too.

**Engagement surfaces.** Widget, Quick Settings tile, launcher shortcuts and brief notifications all open `MainActivity` through `LaunchActions` (one Intent action per entry point). Their settings (`data/EngagementPreferences`: daily brief times, welcome/offer flags) are SharedPreferences, not Room, so they need no migration. Keep them quiet: off by default, silent channel, never ask for notification permission unless the user turns a brief on.

**AI / agent integrations — one shared tool surface.** `ai/tools/` holds the tools, split by area (`TaskTools`, `ScheduleTools`, `NoteTools`, `PlanningTools`, `OverviewTools`) on top of `ToolArgs` (lenient arg parsing, id-or-title resolution) and `ToolContext` (resolvers, JSON builders). `DaymarkToolRegistry` assembles them and is a single shared instance at `DaymarkApplication.toolRegistry`; never construct a new one per call (its create-dedupe mutex and pending-confirmation store must be shared). Destructive tools and FUTURE/ALL series edits return `CONFIRMATION_REQUIRED` with a `confirmationId`. `confirm_action`/`cancel_action` are user-only (`UserOnlyTools`) — front ends must hide them from models and call them only from a user tap; `undo_last_action` restores recent deletes. Assistant prompt rules live in `ai/DaymarkAssistantRules` (the companion keeps a copy in `CompanionLlmClient.ASSISTANT_RULES`). Front ends — add or change tools in `ai/tools/`, not here:
- `McpBridgeService` + `McpRequestHandler` — opt-in MCP Streamable-HTTP server (foreground service, default `127.0.0.1:8765`, LAN opt-in), bearer-token auth, loopback-only `Origin`. `McpRequestHandler` is Android-free and unit-tested.
- `DaymarkAiBridgeProvider` — exported content provider at `${applicationId}.aibridge`, same bearer token, gated by the separate "Companion app access" toggle (`companionAccessEnabled`) and, while "Strict security" (`strictBridgeSecurity`, Settings → Security, on by default) is on, only answers the `com.daymark.companion` package signed with Daymark's key; used by the companion app (`DaymarkBridgeClient`). Besides tool calls it answers `daymark/appearance` (built by `ui/theme/AppearanceSnapshot`: mode, both palettes, fonts, corner radii) so the companion's "Match Daymark" style mirrors the app.
- `ai/LocalLlmClient` + `AiCommandSheet` — in-app assistant against an OpenAI-compatible `/v1` endpoint (HTTPS or loopback-only HTTP), with Confirm/Cancel/Undo cards.
None of these start on boot; all are off by default (the MCP server resumes in `MainActivity.onStart` if enabled). Setup for Hermes/OpenClaw and on-phone models: `docs/connecting-agents.md`. `ToolRegistryTest` (androidTest) covers the registry end to end.

**UI (`ui/`).** Single-activity Compose app. `DaymarkViewModel` is the centralized state holder exposing combined `StateFlow`s from repository flows; mutations go through it (wrapped in a safe-launch helper that surfaces Undo snackbars). `DaymarkApp.kt` hosts navigation, `screens/` are top-level destinations (secondary ones via `MoreDestination`/`MoreScreens.kt`), `sheets/` are modal bottom sheets for create/edit/search/AI, and `theme/` holds theme-mode + accent palettes (persisted via `AppearancePreferencesStore`) and the `Motion` tokens.

## Companion app (`floating-ai-companion`)

Uses `org.json` and no Room/Compose. `FloatingAssistantService` is a `specialUse` foreground service that owns the overlay windows and switches between CHAT (`ChatPanel`), a draggable BUBBLE and a thin EDGE strip (`OverlayViews.kt`); window math is in the pure, unit-tested `OverlayGeometry`, and idle style/side/position persist via `OverlayPreferences`; `CompanionLlmClient` calls either a loopback local model or an HTTPS hosted OpenAI-compatible API (in LOCAL mode it sends only `COMPACT_LOCAL_TOOLS` unless the user turns that off; keep the system prompt free of per-call values such as the current time, since local servers cache the prompt prefix, which includes the tool list); secrets are encrypted with an Android Keystore key and excluded from backups. Its manifest must `<queries>` both `com.daymark.app.aibridge` and `com.daymark.app.debug.aibridge`, plus the `com.daymark.companion.action.BRIDGE_PROVIDER` intent that third-party bridge apps declare to become visible. With "Strict security" on (the default, companion settings → Security), `DaymarkBridgeClient` only sends the bridge token to a Daymark package whose signature matches the companion's, and API calls don't follow redirects; turning it off allows any Daymark build or a third-party bridge authority (see docs/connecting-agents.md §5). So in strict mode both apps must be signed with the same key (debug key for debug builds; its release build uses the same `daymark-release.jks` env vars, but produces an unsigned APK instead of failing when they're missing).

The companion settings screen has no Save button (it saves on Test, Start and `onPause`), shows each Test result inline under its button, and never requests `POST_NOTIFICATIONS` on Start (it is optional, behind the *Notification controls* row). Keep it that way: sideloaded apps that ask for notification and overlay access together trigger Play Protect scam warnings. Daymark's Settings is a menu of `SettingsPage` pages; add new settings to the matching page rather than a new top-level section.

## Docs to keep in sync

When behaviour changes, update the matching docs in the same change: `README.md` (user-facing features, setup, permissions), `context.md` (detailed contributor reference, including tool list and test counts), `changes.md` (release notes, newest first), `docs/connecting-agents.md` (Hermes/OpenClaw/local model/third-party bridge setup) and this file.
