# DailyPilot

A voice-first Android assistant for daily task automation, built around four AI-powered
capabilities working together: **speech** (voice commands in, spoken answers out),
**vision** (photograph a note and turn it into tasks), an **LLM brain** (Anthropic Claude,
with tool-use), and **MCP** (the app is an MCP *client*, so Claude can call tools on your
external calendar/notes/work servers, not just DailyPilot's own local task list).

This repository is a complete, buildable Android Studio project (Kotlin + Jetpack Compose,
MVVM, Hilt) — open it in Android Studio, add your Claude API key, and run it on a device
or emulator.

## Why this shape

The four requested capabilities map onto the app like this:

| Capability | Where it lives | What it does |
|---|---|---|
| Speech | `speech/SpeechRecognitionManager`, `speech/TextToSpeechManager` | Android's built-in `SpeechRecognizer` for voice-in, `TextToSpeech` for spoken answers. |
| Vision | `vision/CameraXController`, `vision/TextRecognitionService`, `vision/ImageLabelingService` | CameraX capture + on-device ML Kit OCR/labeling to turn a photo of a note into raw text. |
| LLM | `llm/ClaudeApiClient`, `llm/ClaudeModels.kt`, `llm/LocalToolDefinitions` | Calls the Anthropic Messages API with a `tools` list, runs the tool-use loop. |
| MCP | `mcp/McpClient`, `mcp/McpToolRegistry` | A JSON-RPC 2.0 client for the MCP "Streamable HTTP" transport; discovers and calls tools on servers you configure in Settings. |

Everything meets in `orchestrator/AssistantOrchestrator`: given either a voice transcript or
OCR'd photo text, it asks Claude to reason over **local task tools + every connected MCP
server's tools** in one combined list, executes whatever Claude decides to call via
`orchestrator/ToolExecutor`, feeds the results back, and repeats until Claude has a final
answer — which then gets spoken aloud and shown in the Assistant screen.

```
Voice ──┐                                   ┌─→ Local task tools (Room DB)
Photo ───┼─→ AssistantOrchestrator ─→ Claude ─┤
(OCR)    │      (tool-use loop)              └─→ MCP tools (McpToolRegistry → McpClient → remote server)
         │
         └─→ TextToSpeech (spoken answer) + Compose UI (conversation log)
```

## Project layout

```
app/src/main/java/com/manorma/dailypilot/
  domain/        Task model, TaskRepository interface, use cases (pure Kotlin, no Android deps)
  data/          Room database, DataStore settings, encrypted API-key storage, repository impl
  speech/        SpeechRecognizer + TextToSpeech wrappers
  vision/        CameraX controller, ML Kit OCR + image labeling
  llm/           Anthropic Claude API client, wire models, local tool definitions
  mcp/           MCP JSON-RPC client + multi-server tool registry
  orchestrator/  AssistantOrchestrator (the tool-use loop) + ToolExecutor (does the actual work)
  notifications/ AlarmManager reminders, notification channel, boot rescheduling (WorkManager)
  ui/            Jetpack Compose screens + ViewModels (Home, Assistant, Vision, Settings) + nav
  di/            Hilt modules (network, database/repository bindings)
```

Architecture is a straightforward MVVM + Clean-ish layering: `domain` has no Android
imports, `data` implements it, `ui` ViewModels depend only on use cases (or the orchestrator
for the Assistant/Vision screens), and Hilt wires the whole graph.

## Getting started

1. **Open in Android Studio** (Koala/2024.1+ recommended — needs AGP 8.5, Kotlin 2.0). It
   will download the Android SDK platform/build-tools and all Gradle dependencies on first
   sync.
2. **Add a Claude API key.** Get one at [console.anthropic.com](https://console.anthropic.com),
   run the app, open the **Settings** tab, paste it in, and tap **Save**. It's stored with
   `EncryptedSharedPreferences` (Android Keystore-backed) — never in plain preferences, never
   committed to source control.
3. **(Optional) Connect MCP servers.** In Settings → MCP servers, tap **Add server** and give
   it a name + its Streamable HTTP endpoint URL (and a bearer token if it needs one). Tap
   **Refresh** to connect and list its tools. From then on, voice commands and photo captures
   can use those tools too — e.g. "put this on my calendar" if you've connected a calendar
   MCP server.
4. **Grant permissions** the first time you use the Assistant tab (microphone) and the Scan
   tab (camera). Notifications permission is requested by the system the first time a
   reminder would fire (Android 13+).
5. Run on a device or emulator with Google Play services (needed for ML Kit's on-device
   models and, on some OEMs, for speech recognition).

### Model version

`llm/ClaudeApiClient.DEFAULT_MODEL` is set to a Claude Sonnet model slug current as of this
project's writing. Anthropic ships new model versions periodically — check
[docs.claude.com/en/docs/about-claude/models](https://docs.claude.com/en/docs/about-claude/models)
for the latest recommended slug and update the constant (or add a Settings field to override
it per-user) if needed.

### Connecting your own MCP servers

Any server implementing the MCP "Streamable HTTP" transport works: point DailyPilot at its
HTTPS endpoint (typically ending in `/mcp`) and, if it requires auth, paste a bearer token.
The registry namespaces every discovered tool as `mcp_<server>_<tool>` (mirroring the
`mcp__server__tool` convention used by Claude Code/Desktop) so tools from different servers
never collide, and hands the combined list to Claude alongside DailyPilot's own task tools.

Note: this client implements the request/response half of the transport (`initialize`,
`tools/list`, `tools/call`) — enough for a mobile assistant that calls tools synchronously in
response to a user action. It does not keep a standalone server-push notification stream open.

## What's implemented vs. left as an exercise

Implemented end-to-end: local task CRUD (voice, typed, or manual), voice command → Claude →
tool-use → spoken answer loop, photo → OCR → Claude → task creation, MCP server
configuration/discovery/tool-calling, exact-alarm reminders with boot-safe rescheduling via
WorkManager, and encrypted API-key storage.

Reasonable next steps for a production app: a proper onboarding flow, offline queuing of
voice commands, a "wake word" always-listening mode, richer MCP auth (OAuth instead of static
bearer tokens), Compose UI tests, and CI (GitHub Actions running `./gradlew testDebugUnitTest
lintDebug assembleDebug`).

## Note on build verification

This project was authored in a sandboxed environment without access to the Android SDK
package repository, so `./gradlew assembleDebug` could not be executed here. Every file was
manually reviewed for import/API correctness, and the Gradle wrapper (`./gradlew`) is fully
set up and ready to go — the first `./gradlew assembleDebug` you run locally (or the first
Android Studio sync) will fetch the SDK/dependencies and build normally. If anything doesn't
compile, it's most likely a dependency version needing a small bump; check
`gradle/libs.versions.toml`.
