# Gate Opener App — Complete Rewrite for Samsung S22 (Android 16)

## Context

I have an existing Android app called "Gate Opener" that runs on an old Huawei Ascend Mate MT1-U06 (Android 4.1.2). The app listens for incoming phone calls, checks if the caller is whitelisted, rejects the call, and triggers a Shelly smart relay via HTTP to open a physical gate. It works, but the old phone has chronic WiFi stability issues that required ugly workarounds (keeping the screen dimly on to prevent the WiFi radio from sleeping).

I now have a **Samsung Galaxy S22 running Android 16** and I want a **completely new, modern app** built from scratch for this phone. The new app must be fully independent from the old codebase — a clean-room implementation using modern Android best practices.

---

## Functional Requirements

### Core Flow
1. The app runs a **foreground service** that listens for incoming phone calls 24/7.
2. When a call comes in, check the caller's number against a **whitelist**.
3. If **whitelisted**: silently reject/screen the call, then trigger the Shelly relay via HTTP.
4. If **not whitelisted**: let the call ring through normally (do not interfere).
5. If the **number is unknown/hidden**: reject the call.

### Shelly Relay Triggering
- The gate is controlled by a **Shelly Pro 1** smart relay on the local WiFi network.
- **Default Shelly URL:** `http://192.168.68.80`
- **Default endpoint:** `/rpc/Switch.Set`
- **Default HTTP method:** `POST`
- **Default payload ON:** `{"id":0,"on":true}`
- **Default payload OFF:** `{"id":0,"on":false}` (derived by replacing `true` with `false`)
- The trigger sequence is: send ON → wait 500ms → send OFF.
- Implement **retry logic**: up to 3 attempts per command, with increasing delay (500ms × attempt number).
- After sending the ON command, **verify** the relay state by calling `GET /rpc/Switch.GetStatus?id=0` and checking the `"output"` field in the JSON response.
- Also support **Shelly Gen1** devices as fallback: `GET /relay/0?turn=on` and `GET /relay/0?turn=off`.
- The Shelly endpoint, method, and payload must be **configurable** in the app settings (not hardcoded).
- A **ping/reachability check** should use `GET /shelly` (works on all Shelly devices), with a 3-second timeout.

### Whitelist
The following phone numbers must be pre-configured as the default whitelist:
```
+32477707305
+32480891081
+32477783774
+32468498861
```

Whitelist matching must be **flexible**:
- Normalize numbers by stripping all non-digit characters (except leading `+`).
- Also match on the **last 9 digits** to handle different country code formats (e.g., `+32477707305` matches `0477707305`).

### Configuration
The app must support the following settings, editable from the UI:
- **Shelly URL** (default: `http://192.168.68.80`)
- **Shelly endpoint** (default: `/rpc/Switch.Set`)
- **Shelly HTTP method** (default: `POST`)
- **Shelly payload** (default: `{"id":0,"on":true}`)
- **Whitelist** (newline-separated phone numbers)
- **Network config URL** (optional) — a URL to a JSON file that can remotely update all settings
- **Network config username/password** (optional) — HTTP Basic Auth for the config URL

### Remote Configuration (Network Config)
- If a config URL is set, the app periodically fetches (every 5 minutes) a JSON config from that URL.
- The JSON format:
```json
{
  "shelly_url": "http://192.168.68.80",
  "shelly_method": "POST",
  "shelly_endpoint": "/rpc/Switch.Set",
  "shelly_payload": "{\"id\":0,\"on\":true}",
  "whitelist": [
    "+32477707305",
    "+32480891081",
    "+32477783774",
    "+32468498861"
  ],
  "reload_interval_minutes": 5
}
```
- Supports optional HTTP Basic Authentication.

### Local Configuration (File-based)
- The app should also watch a local JSON config file at `<external storage>/GateOpener/config.json`.
- Same JSON format as the network config.
- If the file changes, reload automatically using a `FileObserver` (or modern equivalent).
- If the file doesn't exist on first launch, create a sample config file.

### Heartbeat / Keep-Alive
- Every **5 minutes**, ping the Shelly device to verify WiFi connectivity.
- Log failures. If the Shelly was unreachable and then recovers, log the recovery.
- No aggressive workarounds needed — the S22 has reliable WiFi management. A simple `PARTIAL_WAKE_LOCK` + `WifiLock(WIFI_MODE_FULL_HIGH_PERF)` should suffice.

### Boot Persistence
- The service must **auto-start on device boot**.
- Use `RECEIVE_BOOT_COMPLETED` and start the foreground service.

### Activity Log
- Maintain an in-app activity log (last 50 entries) stored in SharedPreferences (or DataStore).
- Log format: `dd-MM HH:mm:ss - <message>`
- Belgian date format (day-month, 24h clock).
- **Successful gate trigger:** single line: `dd-MM HH:mm:ss - +32477707305 - WHITELISTED - SUCCESS`
- **Failed gate trigger:** include error details and WiFi diagnostics: `dd-MM HH:mm:ss - +32477707305 - WHITELISTED - FAILURE | <error details> | WiFi: <SSID>, RSSI: <X>dBm, Speed: <Y>Mbps`
- **Unknown/rejected calls:** `dd-MM HH:mm:ss - +32471234567 - UNKNOWN - REJECTED`
- **No WiFi info on success** — only report WiFi diagnostics on failure.
- Display the log in the main activity UI with a monospace font.
- Broadcast log updates to refresh the UI in real-time.

### UI
The main activity should have:
- **Status indicator** (service running/stopped, with color: green/red)
- **Start/Stop service** buttons
- **Settings section**: Shelly URL, endpoint, method, payload inputs
- **Network config section**: URL, username, password inputs + "Reload Local" and "Reload Network" buttons
- **Whitelist editor** (multi-line text field)
- **Test button** — manually trigger the Shelly relay
- **Save button**
- **Activity log** display (monospace, scrollable)
- **Version display** at the bottom

---

## Technical Requirements

### Target Platform
- **Device:** Samsung Galaxy S22
- **OS:** Android 16
- **Language:** Kotlin
- **Min SDK:** 28 (Android 9 Pie)
- **Target SDK:** 35
- **Compile SDK:** 35

### Dependencies
- **AndroidX** (AppCompat, Core KTX)
- **Material Design 3** components for the UI
- No third-party HTTP libraries needed — use `HttpURLConnection` or `java.net.URL` (same as the old app, keeps it simple)

### Call Screening (CRITICAL — different from old app)
The old app used `BroadcastReceiver` on `PHONE_STATE` + reflection-based `ITelephony.endCall()` to reject calls. **This does NOT work on modern Android.**

The new app **must** use the `CallScreeningService` API (available since Android 7):
- Extend `android.telecom.CallScreeningService`
- Override `onScreenCall(Call.Details callDetails)` to inspect incoming calls
- Use `respondToCall(callDetails, CallResponse)` to:
  - **Reject** whitelisted calls silently (disallow call, skip notification, skip call log)
  - **Reject** hidden/unknown number calls
  - **Allow** non-whitelisted calls to ring through normally
- The user must set this app as the **default call screening app** in the phone's settings (provide instructions in the UI)
- After screening/rejecting a whitelisted call, trigger the Shelly relay from the service

### Foreground Service
- Create a **Notification Channel** (required since Android 8)
- Use `startForeground()` with a persistent low-priority notification
- Declare `foregroundServiceType` in the manifest (use `phoneCall` type)
- The notification should show the app name and "Gate Opener Active"

### Permissions
Required permissions:
```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
<uses-permission android:name="android.permission.CHANGE_WIFI_STATE" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.READ_PHONE_STATE" />
<uses-permission android:name="android.permission.READ_CALL_LOG" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_PHONE_CALL" />
```

**Runtime permissions** must be requested at app start for:
- `READ_PHONE_STATE`
- `READ_CALL_LOG`
- `POST_NOTIFICATIONS` (Android 13+)

### Wake Lock Strategy
- **`PARTIAL_WAKE_LOCK`** only — keeps the CPU awake. No screen wake lock needed on the S22.
- **`WifiLock(WIFI_MODE_FULL_HIGH_PERF)`** — keeps WiFi at full performance.
- This combination should be sufficient. The old app needed `SCREEN_DIM_WAKE_LOCK` because the Huawei's firmware killed WiFi during deep sleep — the S22 does NOT have this problem.

### CI/CD (GitHub Actions)
Set up a GitHub Actions workflow (`.github/workflows/build.yml`) that:
1. Triggers on push to `main`/`master` and on `workflow_dispatch`
2. Uses JDK 17
3. Sets up Android SDK
4. Generates a debug keystore
5. Builds debug and release APKs with Gradle
6. Uploads APK artifacts (retention: 30 days)

---

## Project Structure

```
app/
├── src/main/
│   ├── java/com/microprojects/gateopener/
│   │   ├── MainActivity.kt
│   │   ├── GateOpenerService.kt          (foreground service, wake locks, heartbeat)
│   │   ├── GateCallScreeningService.kt   (CallScreeningService implementation)
│   │   ├── BootReceiver.kt               (auto-start on boot)
│   │   ├── ShellyClient.kt               (HTTP communication with Shelly devices)
│   │   ├── WhitelistManager.kt           (phone number matching)
│   │   ├── ActivityLogger.kt             (in-app logging)
│   │   ├── LocalConfigLoader.kt          (file-based config with FileObserver)
│   │   └── NetworkConfigLoader.kt        (remote JSON config fetcher)
│   ├── res/
│   │   ├── layout/activity_main.xml
│   │   ├── values/strings.xml
│   │   └── values/themes.xml
│   └── AndroidManifest.xml
├── build.gradle.kts                       (use Kotlin DSL)
└── .github/workflows/build.yml
```

Package name: `com.microprojects.gateopener`

---

## What NOT to include
- No `SCREEN_DIM_WAKE_LOCK` or screen brightness hacks (old phone workaround)
- No `PROCESS_OUTGOING_CALLS` permission (deprecated)
- No `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` (use scoped storage)
- No `WRITE_SETTINGS` permission (was for brightness hack)
- No reflection-based call rejection (`ITelephony.endCall()`)
- No `android.support.*` imports — use `androidx.*` only
- No WiFi reassociation retry rounds (old phone workaround)

---

## Samsung S22-Specific Requirements

The Samsung Galaxy S22 has **Samsung-specific battery management** on top of standard Android Doze that can aggressively kill background services. The app must handle this:

### Battery Optimization Exclusion
- On first launch, request the user to **exclude the app from battery optimization** using `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` intent.
- Add the permission: `<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />`

### Samsung-Specific Instructions in the App
The app UI should include a "Setup Guide" section (or a first-launch dialog) that instructs the user to:
1. **Set as default Call Screening app:** Settings → Apps → Default apps → Caller ID & spam → select "Gate Opener"
2. **Disable battery optimization:** Settings → Apps → Gate Opener → Battery → Unrestricted
3. **Remove from Sleeping Apps:** Settings → Battery → Background usage limits → remove "Gate Opener" from "Sleeping apps" and "Deep sleeping apps"
4. **Disable Adaptive Battery** (optional): Settings → Battery → Adaptive Battery → Off
5. **Lock app in Recents** (optional): Open the app → Recent apps → tap the app icon → "Lock this app"

### Samsung OneUI Foreground Service Behavior
- Samsung OneUI may show a persistent notification for foreground services. This is expected behavior and should not be dismissed.
- Use `FOREGROUND_SERVICE_PHONE_CALL` type to signal to the OS that this service handles telephony, which gives it higher priority in Samsung's task killer.

---

## Important Notes
- The app ID must remain `com.microprojects.gateopener` for consistency.
- The phone will be connected to WiFi network where the Shelly is at `192.168.68.80`.
- The phone will be on a charger 24/7 — battery optimization is not a concern, but we must still exclude from battery optimization and Samsung's sleeping apps to guarantee reliable background operation.
- Use Belgian locale for date formatting (`dd-MM HH:mm:ss`).
- The app should guide the user to set it as the default Call Screening app on first launch.
- The Samsung S22 has a Qualcomm Snapdragon 8 Gen 1 with reliable WiFi 6 — no WiFi workarounds should be needed.
