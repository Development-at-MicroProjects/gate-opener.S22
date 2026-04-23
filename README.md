# Gate Opener (Samsung S22 / Android 16)

Clean-room Kotlin rewrite of the Gate Opener Android app. Listens for incoming calls,
rejects hidden/unknown numbers, silently rejects whitelisted callers and fires a
Shelly smart relay over HTTP to open a gate.

## Highlights

- `CallScreeningService` (Android 7+) — no deprecated reflection tricks.
- Foreground service (`FOREGROUND_SERVICE_PHONE_CALL`) with `PARTIAL_WAKE_LOCK` +
  `WifiLock(WIFI_MODE_FULL_HIGH_PERF)`.
- Configurable Shelly URL / endpoint / HTTP method / payload; Gen2 RPC by default,
  Gen1 `/relay/0?turn=` fallback auto-detected.
- Retry (3 attempts) + verify via `GET /rpc/Switch.GetStatus?id=0`.
- Heartbeat ping every 5 minutes (`GET /shelly`).
- Local config file watcher (`<app external files>/GateOpener/config.json`) and
  optional remote JSON config with HTTP Basic auth.
- Activity log (last 50 entries, Belgian `dd-MM HH:mm:ss` format).
- Boot receiver auto-starts the service.
- GitHub Actions CI builds debug + release APKs.

## Requirements

- Android Studio Ladybug+ (AGP 8.6, Kotlin 2.0, JDK 17).
- `compileSdk` / `targetSdk` 35, `minSdk` 28.

## Build

### Via GitHub Actions (easiest — no local toolchain)

Push to `main` / `master` or run the workflow manually. The workflow `Build Android APK`
generates a debug keystore, builds debug + release APKs, and uploads them as artifacts
(`gate-opener-s22-debug`, `gate-opener-s22-release`), retained 30 days. Download, unzip,
and `adb install -r app-debug.apk` or side-load via Samsung My Files.

### Locally (Android Studio or CLI)

```powershell
gradle assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.
Android Studio will auto-sync Gradle and provide its own debug keystore.

## First-run setup on the S22

1. Grant runtime permissions when prompted.
2. Tap **Set as Call Screening app** → select Gate Opener.
3. Tap **Disable battery optimization** → allow.
4. Settings → Battery → Background usage limits → remove Gate Opener from
   *Sleeping apps* and *Deep sleeping apps*.

## Config file

`Android/data/com.microprojects.gateopener/files/GateOpener/config.json`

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
