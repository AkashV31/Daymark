# Daymark 🧭

> **A calm, offline-first personal organization system for Android, with an optional AI companion.**
> Tasks, recurring schedules, deadlines, notes, courses and long-term goals in one place, with no cloud lock-in, tracking or subscriptions.

[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Android Min SDK](https://img.shields.io/badge/Android-10.0%2B%20(API%2029)-brightgreen.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0-purple.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](https://developer.android.com/jetpack/compose)

---

## 🌟 Overview

This repository contains two Android apps:

| App | Module | Package | What it is |
|---|---|---|---|
| **Daymark** | `:app` | `com.daymark.app` (`.debug` suffix in debug builds) | The organizer. All your data lives here, on the device. |
| **Daymark Companion** | `:floating-ai-companion` | `com.daymark.companion` | An optional floating AI assistant that works over any app and reads/writes Daymark through a secured bridge. |

Daymark works fully on its own. Every AI feature (the in-app assistant, the companion and the MCP server for agents such as Hermes or OpenClaw) is **off until you turn it on**.

---

## ✨ Daymark features

### 📋 Tasks & subtasks
* Priorities `Low`, `Normal`, `High`, `Critical`, with subtle indicators.
* Subtask checklists with live progress.
* Link tasks to projects, goals, courses and categories; add time estimates and notes.

### 🔁 Recurrence engine
* Daily, weekdays, weekly (multi-day), monthly (anchored to the start day, clamped in short months) and custom intervals.
* End never, on a date, or after a number of occurrences.
* Edit *this occurrence*, *this and future*, or *the whole series*.
* Occurrences are projected virtually, not stored one by one, so long series stay fast.

### 📅 Schedule
* **Day**, **3 days**, **Week**, **Month** and **Agenda** views.
* Tasks, events and deadlines on one timeline.

### ⏰ Reliable reminders
* Exact alarms (`setExactAndAllowWhileIdle`) that fire even after the app is swiped away or the phone is dozing.
* Restored automatically after reboot, app update, time, date or timezone changes.
* Complete or snooze (10 min) from the notification.
* "Loud reminders" uses the alarm stream; 9 bundled tones, the system default, or your own imported sound.

### 🎯 Goals, 🗂️ projects & 📚 courses
* Goals with milestones and progress that includes linked task activity.
* Multi-step projects with milestones.
* Courses with credit hours, instructors and module checklists.

### 📝 Notes
* Pinned and searchable notes; search covers titles and body text.

### ⚡ Quick capture
* Offline natural-language parsing:
  ```
  Submit research draft tomorrow at 5pm !high #college
  ```
  Understands relative dates (`tomorrow`, `next friday`), times (`5pm`, `14:30`), priorities (`!critical`, `!high`) and categories (`#tag`).

### ⏱️ Focus & insights
* Pomodoro focus timer (15 to 90 minutes) with task linking and ambient audio.
* Weekly completion insights, a kind "days in a row" streak and a Monday recap of last week.

### 🏠 Widget, shortcuts & daily brief
* **Today widget:** today's tasks (tap the circle to complete), the next event and a + button for quick capture.
* **Quick Settings tile** (*Daymark capture*) and launcher shortcuts for Quick capture, New task and Focus.
* **Daily brief (optional, off by default):** a silent morning summary and an evening "Plan tomorrow" nudge, set in Settings → Notifications & sounds.

### 🎨 Appearance
* Light, dark or system theme mode.
* 10 accent palettes (Indigo, Lavender, Ocean, Sage, Rose, Graphite, Ember, Midnight, Mocha, Aurora) plus Material You **Dynamic** color on Android 12+.
* 3 design styles (Calm Studio, Editorial Paper, Crisp Minimal) and 5 font choices (Figtree, Plus Jakarta Sans, Newsreader & Figtree, Inter Studio, System Sans), or "match design style".
* Reorderable home dashboard sections.
* Adaptive launcher icon with an Android 13+ themed (monochrome) version, and light/dark splash screens.

### 🔒 Private by default
* No telemetry, ads, analytics or cloud sync.
* Data stays in a local Room (SQLite) database.
* One-tap JSON **backup & restore**. Backups never contain AI tokens or API keys, and Android cloud backup is disabled.

---

## 🤖 AI & agent integrations (all optional)

Every AI front end uses **one shared tool registry** with 41 tools: overview and search, tasks and subtasks, reminders, events, deadlines, notes, goals, projects and courses (create, read, update, complete, delete), plus `confirm_action`, `cancel_action` and `undo_last_action`.

* **Deletes and bulk series edits always need your tap.** The tool returns `CONFIRMATION_REQUIRED` and only a user tap on **Confirm** runs it. `confirm_action` and `cancel_action` are hidden from the AI model.
* Recent deletes can be undone.

| Front end | How it connects | Turn on in |
|---|---|---|
| **Daymark Companion** (floating assistant) | Daymark's content provider `${applicationId}.aibridge` + bearer token | Daymark → Settings → *AI & connected apps* → **Companion app access** |
| **In-app assistant** ("Ask AI") | OpenAI-compatible `/v1` endpoint (HTTPS, or HTTP on this phone only) | Same section → **In-app assistant** |
| **MCP server** (Hermes, OpenClaw, other MCP clients) | MCP Streamable HTTP on `127.0.0.1:8765/mcp` + bearer token; LAN access is a separate opt-in | Settings → *AI & connected apps* → **Local MCP server** |

Nothing starts on boot. The MCP server resumes when you open Daymark if you left it enabled.

Step-by-step setup for Hermes, OpenClaw, an on-phone model (Termux + llama.cpp) and third-party apps: **[docs/connecting-agents.md](docs/connecting-agents.md)**.

### 🛡️ Security switches

Both apps have a **Security** section with **Strict security on by default**:

| | Strict security **on** (default) | Strict security **off** (for developers) |
|---|---|---|
| **Daymark** (Settings → Security) | The bridge provider only answers the official Daymark Companion, signed with the same key as Daymark. | Any app holding the bearer token can connect. |
| **Companion** (Settings → Security) | Sends its token only to the official Daymark, signed with the same key, and never follows HTTP redirects with your API key. | Can connect to any Daymark build or a third-party bridge app you name, and may follow redirects. |

Always on, regardless of the switches:
* Every connection needs the bearer token, compared in constant time.
* The MCP server rejects requests from web pages (`Origin` check), limits request size and connections, and stays on this phone unless you allow LAN.
* Tokens and API keys are never logged. The companion encrypts them with an Android Keystore key.
* Hosted models must use HTTPS. Plain HTTP is only allowed to `localhost`, `127.0.0.1` or `::1`.
* Other apps can't trigger Daymark's reminder rescheduling.

> **Signing note:** with Strict security on, Daymark and the companion must be signed with the same key: both debug builds or both release builds.

---

## 🪟 Daymark Companion

A separate app that runs a movable assistant over any app.

* **Chat, bubble or edge strip.** *Minimize* collapses the chat to a draggable orb bubble or a thin edge strip (left or right). Tapping outside the chat also collapses it. Drag the bubble to the bottom to close it. An unread dot shows replies that arrived while it was minimized.
* **Three model choices:**
  * **Gemini:** paste a Gemini API key; the endpoint is filled in for you.
  * **Other API:** any HTTPS OpenAI-compatible API (for example OpenAI or OpenRouter).
  * With either hosted choice, prompts and the Daymark data the AI looks up are sent to that provider.
  * **On this phone:** a model server on the phone (for example llama.cpp in Termux on `127.0.0.1:8080`). Nothing leaves the device. "Compact tools" sends only the core 16 tools, which suits small models.
* **Match Daymark** (default style) mirrors Daymark's theme mode, accent, design style, font and corner radius.
* Confirm/Cancel cards for deletes, with Undo.
* Starter prompt chips, cancel, clear, and a collapsible tool log.

**Setup**
1. In Daymark: Settings → *AI & connected apps* → turn on **Companion app access** → **Copy token for companion app**.
2. In the companion, step 1 *Connect Daymark*: paste the token and tap **Test**. Step 2 *AI model*: pick **Gemini** (just paste a key from aistudio.google.com/apikey), **Other API** (endpoint, model ID, key) or **On this phone**, and tap **Test**. Each result appears right under its button. Settings save automatically.
3. **Start floating assistant** and grant *Display over other apps*. You can also long-press the companion's launcher icon → *Assistant*.

If Daymark is reinstalled or its data is cleared, its token changes. Copy it into the companion again.

---

## 🏗️ Architecture

```
com.daymark.app/                (:app)
├── ai/                         # In-app assistant client + assistant rules
│   └── tools/                  # Shared tool registry: Task/Schedule/Note/Planning/Overview tools,
│                               # ToolArgs, ToolContext, pending confirmations, undo
├── data/                       # Room entities, DAOs, migrations (schema v3), repository,
│                               # BackupManager, AiIntegrationConfig, appearance preferences
├── domain/                     # Pure logic: RecurrenceEngine, ReminderPlanner, QuickCaptureParser,
│                               # CompletionInsights, focus/PomodoroRules, assistant context
├── notifications/              # Alarms and receivers, MCP server, AI bridge content provider
└── ui/                         # Compose UI: screens/, sheets/, components/, theme/,
                                # DaymarkViewModel (central state), DaymarkApp (navigation)

com.daymark.companion/          (:floating-ai-companion, Android Views, no Compose/Room)
├── FloatingAssistantService    # Foreground overlay service: chat / bubble / edge strip
├── ChatPanel, OverlayViews     # Overlay UI; OverlayGeometry holds the pure window math
├── CompanionLlmClient          # OpenAI-compatible tool-call loop (local or hosted)
├── DaymarkBridgeClient         # Talks to Daymark's provider (signature-checked in strict mode)
├── CompanionPreferences        # Settings + Keystore-encrypted secrets
└── CompanionPalette, DaymarkAppearance  # Theming, "Match Daymark"
```

* **Language:** Kotlin 2.0 · **UI:** Jetpack Compose + Material 3 (BOM `2024.12.01`) in Daymark; Android Views in the companion
* **Persistence:** Room `2.6.1` · **Concurrency:** coroutines + `StateFlow` · **Serialization:** `kotlinx.serialization`
* **Desugaring:** `desugar_jdk_libs:2.1.4` for `java.time`
* **Min SDK** 29 (Android 10) · **Target SDK** 35 (Android 15) · **JDK** 17

---

## 🚀 Building & running

### Prerequisites
* Android Studio Ladybug or newer, or the command-line Android SDK (Platform 35, Build-Tools 35)
* JDK 17

### Clone
```bash
git clone https://github.com/AkashV31/Daymark.git
cd Daymark
```

### Build both debug APKs
```bash
./gradlew :app:assembleDebug :floating-ai-companion:assembleDebug     # Windows: .\gradlew.bat ...
```
Outputs: `app/build/outputs/apk/debug/app-debug.apk` and `floating-ai-companion/build/outputs/apk/debug/floating-ai-companion-debug.apk`. Install Daymark first.

### Tests
```bash
./gradlew testDebugUnitTest                                                   # JVM unit tests, both apps (what CI runs)
./gradlew :app:testDebugUnitTest --tests "com.daymark.app.domain.RecurrenceEngineTest"   # one class
./gradlew :app:connectedDebugAndroidTest                                      # instrumented tests, needs a device/emulator
```
Connected tests reinstall the app, which wipes its data and changes the bridge token. Add `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to keep the app installed afterwards, then copy the new token into the companion.

### Release builds
Both apps are signed with the same keystore (required for Strict security). Create the git-ignored `daymark-release.jks` at the repo root and set the credentials as environment variables:
```bash
keytool -genkeypair -v -storetype JKS -keystore daymark-release.jks -alias daymark -keyalg RSA -keysize 2048 -validity 10000
# set KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD, then:
./gradlew assembleRelease
```
* Release builds use R8 minification and resource shrinking.
* Daymark's release build fails without the keystore. The companion's release build produces an unsigned APK instead.
* Never commit the keystore or its passwords.

### CI
`.github/workflows/build.yml` runs on pushes and pull requests to `main`: unit tests, debug builds, then release builds signed with a throwaway key.

---

## 📱 Permissions

**Daymark**

| Permission | Purpose |
|---|---|
| `POST_NOTIFICATIONS` | Reminder notifications and the optional daily brief (Android 13+) |
| `SCHEDULE_EXACT_ALARM` | Reminders (and the daily brief) at the exact minute |
| `RECEIVE_BOOT_COMPLETED` | Restore reminders after a restart |
| `VIBRATE` | Vibration with reminders |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the user-enabled MCP server running |
| `INTERNET` | MCP server and the optional AI model endpoint |

**Daymark Companion**

| Permission | Purpose |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Draw the assistant over other apps |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the user-started overlay running |
| `POST_NOTIFICATIONS` | Optional, never requested on Start: the *Notification controls* row adds Open chat / Settings / Stop to the notification shade. The bubble works without it. |
| `INTERNET` | Reach the configured model (hosted HTTPS or on-phone) |

---

## 📚 More documentation

| File | Contents |
|---|---|
| [docs/connecting-agents.md](docs/connecting-agents.md) | Hermes, OpenClaw, on-phone models, connecting third-party apps |
| [context.md](context.md) | Detailed repository reference for contributors |
| [changes.md](changes.md) | Release notes |
| [CLAUDE.md](CLAUDE.md) | Guidance for AI coding assistants working in this repo |

---

## 📄 License

```
Copyright 2026 Akash Vishwakarma

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
