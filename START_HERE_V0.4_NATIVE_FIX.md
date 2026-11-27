# MelaReady v0.4 — Native Create / Join Event Repair

## What changed

The older app placed **Create Event** behind an HTML/JavaScript button embedded in an Android WebView. A tap animation did not prove a backend API request was sent. Version **0.4** adds `app/src/main/java/com/tripathitechnologies/melaready/ui/ServerEvents.kt`: a **native Jetpack Compose** setup screen. No JavaScript or WebView is involved in authentication, creating an event, joining an event, copying invite codes, or displaying errors.

Tapping **Home → Create a shared event** (or **Team → Create or join a shared event**) now opens this screen. The other tabs (Home, Team, Practice, Map, Help) remain. The original browser-based shared team workspace is still available for advanced features such as task assignment and reports.

## IMPORTANT: make sure you build this version

Extract this ZIP to a NEW folder. In Android Studio, open the inner `MelaReady` folder containing `settings.gradle.kts`, not your existing old folder. Wait for Gradle sync to finish. Use `Build > Build APK(s)` or the terminal:

```powershell
.\gradlew.bat :app:assembleDebug
```

The generated APK will be at `app\build\outputs\apk\debug\app-debug.apk`. Its version should be **0.4.0** (`versionCode=4`). Install/run this newly built APK. Your *previously uploaded* APK was built from older sources and cannot be fixed by changing the Python server alone.

## Start the backend (Windows PowerShell)

Open a terminal at the NEW project root (the folder that contains `server` and `gradlew.bat`), then run:

```powershell
python server/server.py --host 0.0.0.0 --port 8080
```

**Important:** `MelaReady demo server: http://0.0.0.0:8080` is OUTPUT from the server, NOT a command to type. Keep the terminal open and use a second one to test:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/health
```

Expected: `ok: true` and `version: 0.4.0`. If the version is different, an older server is running; stop it and start this v0.4 server instead. Do not run two servers on port 8080 simultaneously.

## Test the native screen

1. Open the **newly built** v0.4 app and tap **Home → Create a shared event**. The page should say `LIVE EVENT SETUP · V0.4`.
2. For the **Android emulator** use `http://10.0.2.2:8080` as the backend address. For a real phone on the same Wi-Fi use `http://<YOUR_LAPTOP_IPV4>:8080`. Your previous screenshot showed `192.168.31.239` (use that ONLY if `ipconfig` still confirms it).
3. Tap **Check backend connection**. A successful response shows `Backend connected. Server version: 0.4.0`.
4. **Sign in** (or **Create account**) using a test account. You must sign in to create a server-backed event.
5. Enter **Event name** and **Venue / district**, then tap **Create Event**. A request is sent to `POST /api/event/create`. You should see **Event saved on backend!** and an uppercase invite code such as `ABC123` (example only). Tap **Copy invite code**.
6. On a second device/account connected to this SAME Python backend, enter that code and tap **Join Event**. The server writes membership to SQLite.
7. To verify the server received your action, watch its terminal for `POST /api/event/create HTTP/1.1` with status `201`, then `/api/event/join` with status `200`.

The native screen always displays `Status` or `Error` after every request. It will report failures such as wrong host, server stopped, invalid input, expired login, or unreachable Wi-Fi instead of doing nothing.

## Notes

- Saved database: `server/melaready_demo.sqlite3` in the project directory where that backend is actually running.
- Creating an **offline practice event** is different: it does not contact the server or give an invite code. Choose **Create a shared event** instead.
- The native login token is kept in app memory, not written to plain SharedPreferences. If the app process restarts, sign in again.
- The optional advanced web workspace has its **own login** and still requires connecting to the server. Create / Join in the native screen does not require opening that web page.
- This is a LAN-only demo server using HTTP, not a secure public deployment. Use test credentials, a trusted Wi-Fi network, and do not use this prototype as a live emergency dispatch service.
- Android SDK / Gradle Android dependencies are unavailable in this execution environment. Backend tests have been run, but the native APK must be compiled and tested in Android Studio.
