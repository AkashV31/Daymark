# Connecting AI agents and local models to Daymark

Daymark exposes one tool surface (41 tools: tasks, events, deadlines, notes, goals, projects,
courses, plus confirm/undo) through three doors. All are off until you turn them on.

| Door | Who uses it | Where to enable |
|---|---|---|
| MCP server (`http://127.0.0.1:8765/mcp`) | Hermes Agent, OpenClaw, any MCP client | Daymark → Settings → AI & connected apps → Local MCP server |
| Companion bridge (content provider) | The Floating AI Companion app | Settings → AI & connected apps → Companion app access (also see Settings → Security) |
| In-app assistant | Daymark's own AI sheet | Settings → AI & connected apps → In-app assistant |

All three use the same bearer token (Settings → "Copy token for companion app", or
"Copy agent connection config" for MCP). Deletes and bulk edits never run straight away:
they return `CONFIRMATION_REQUIRED`, and the agent must ask you before calling `confirm_action`.

## 1. Reach the phone's MCP server from your computer

Hermes and OpenClaw normally run on a computer or server. Pick one:

**USB (recommended, nothing leaves the cable).** With USB debugging on:

```powershell
adb forward tcp:8765 tcp:8765
```

The endpoint on the computer is then `http://127.0.0.1:8765/mcp`.

**Wi-Fi.** In Daymark turn on "Allow LAN access"; Settings shows the endpoint
(`http://<phone-ip>:8765/mcp`). The token travels over plain HTTP, so use this only on a network
you trust.

The server starts when you enable it and resumes whenever you open Daymark (Android does not let
it start at boot). Keep Daymark's notification visible while an agent is connected.

Quick check from the computer (replace the token):

```powershell
curl.exe -s http://127.0.0.1:8765/mcp -H "Authorization: Bearer YOUR_TOKEN" -H "Content-Type: application/json" -H "Accept: application/json, text/event-stream" -d '{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}'
```

## 2. Hermes Agent

Put the token in `~/.hermes/.env`:

```
DAYMARK_TOKEN=paste-the-token-here
```

Add the server to `~/.hermes/config.yaml` (remote servers default to Streamable HTTP, which is
what Daymark speaks):

```yaml
mcp_servers:
  daymark:
    url: "http://127.0.0.1:8765/mcp"
    headers:
      Authorization: "Bearer ${DAYMARK_TOKEN}"
```

Then run `/reload mcp` in a chat (or start a new session) and check it with
`hermes mcp test daymark`. To give a small model fewer tools, add for example
`tools: { include: ["get_overview", "search_all", "add_task", "update_task", "complete_task"] }`.

## 3. OpenClaw

Add the server under `mcp.servers` in your OpenClaw config. Set `transport` explicitly: OpenClaw
defaults to SSE, and Daymark serves Streamable HTTP.

```json5
{
  mcp: {
    servers: {
      daymark: {
        url: "http://127.0.0.1:8765/mcp",
        transport: "streamable-http",
        headers: { Authorization: "Bearer ${DAYMARK_TOKEN}" }
      }
    }
  }
}
```

Set `DAYMARK_TOKEN` in OpenClaw's environment, then verify with
`openclaw mcp doctor daymark --probe` (or `openclaw mcp status --verbose`). A running Gateway
needs its own reload/restart to pick up the change. `toolFilter.include` limits the tools.

## 4. Local model on the phone for the Floating Companion

The companion's "On this phone" model choice talks to any OpenAI-compatible server on
`127.0.0.1`. With [Termux](https://github.com/termux/termux-app/releases):

```sh
pkg upgrade -y          # needed once; the base image's C++ runtime is too old for llama.cpp
pkg install -y llama-cpp
# download a GGUF model into Termux's home (not /sdcard, which is much slower to read), e.g.
# Qwen3-1.7B-Q4_K_M (~1.1 GB) or Qwen3-4B-Instruct-2507-Q4_K_M (~2.5 GB, better tool use)
termux-wake-lock
llama-server -m ~/model.gguf --host 127.0.0.1 --port 8080 --jinja -c 8192 --reasoning-budget 0
```

In the companion: AI model → On this phone, endpoint `http://127.0.0.1:8080/v1`, model ID = any name
(llama-server serves one model), then Test model. Keep "Compact tools for small models" on:
it sends the 16 everyday tools instead of the full set, roughly halving the prompt.

Android closes background apps when memory runs low, and llama-server goes with Termux. Keep
`termux-wake-lock` on, set Termux to "Unrestricted" in Android's battery settings, and prefer a
model under about a third of the phone's RAM. If the companion says it can't reach the local
model, start llama-server again.

Expect the first message after starting the server to take longest (the model reads the whole
tool list once); later messages reuse llama-server's prompt cache and are much faster. 1.7B
models handle simple requests ("add X on Friday 5pm", "what's due this week"); use a 4B model or
a hosted API for multi-step planning.

## 5. Connecting your own app to the Floating Companion

By default the companion runs with **Strict security** on (companion settings → Security). In that mode
it only talks to the official Daymark app signed with the same key as the companion, and never follows
HTTP redirects with your API key. To point it at another app that exposes the same bridge:

1. In your app, export a `ContentProvider` (for example `com.example.app.aibridge`) whose `call()` handles:
   - `tools/list`: return `{"ok":true,"tools":[{"name","description","inputSchema","userOnly"}]}`
   - any tool name: run it with the JSON-object `arg` and return the result JSON
   - optionally `daymark/appearance` for theme matching (errors are ignored)

   Read the caller's token from the `auth_token` extra, and put the JSON string in the `result_json`
   key of the returned `Bundle`. Reject calls with a missing or wrong token.
2. So the companion can see your app on Android 11+, add any exported component (an activity or service is
   fine) with this intent filter:
   ```xml
   <intent-filter>
       <action android:name="com.daymark.companion.action.BRIDGE_PROVIDER" />
   </intent-filter>
   ```
3. In the companion, turn off **Strict security**, enter your provider authority and paste your app's
   token into the bearer-token field. Leave the authority blank to use Daymark without the signature check.

With Strict security off, the token goes to whichever app owns that authority, so only use apps you trust.

### Letting another app use Daymark's tools

Daymark has its own **Strict security** switch (Daymark Settings → Security), also on by default. While
it's on, Daymark's bridge provider (`com.daymark.app.aibridge`) only answers the official Daymark
Companion signed with Daymark's key. To let another app call it, turn that switch off and give the app
your bridge token (Settings → AI & connected apps → Copy token for companion app). The app calls the provider
with the same `call()` protocol as above. MCP clients such as Hermes and OpenClaw aren't affected by
this switch: they connect through the MCP server.
