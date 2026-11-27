# MelaReady v0.3 — Create Event + Join Event Fix

## Start the server (required for real invite codes)

On Windows, double-click `RUN_SERVER_WINDOWS.bat` **or** run from the project folder:

```powershell
python server/server.py --host 0.0.0.0 --port 8080
```

The terminal should show the MelaReady server running on port 8080. Keep the terminal open while testing. SQLite data is stored in `server/melaready_demo.sqlite3` and survives server restarts. Stop the previous v0.2 server before starting this one so you do not accidentally keep serving the old code.

## Phone 1: create a connected event

1. Open the updated Android project in Android Studio and run/build it. The project folder is `MelaReady` (containing `settings.gradle.kts`).
2. From **Home**, tap **Create a shared event**; or from **Team**, tap **Create or join a shared event**.
3. Enter the **Team server URL**:
   - Android emulator: `http://10.0.2.2:8080`
   - Physical Android phone on the same Wi-Fi: `http://<computer-LAN-IPv4>:8080`, e.g. `http://192.168.31.250:8080` *only if that is your current PC address*.
4. Tap **Connect · Create or Join Event** and sign in. If this is your first time, tap **Create account**.
5. Enter **Event name** and **Venue**, then tap **Create Event**.
6. A success card now shows your server-generated code, e.g. `ABC123` (example only). Tap **Copy code**, then **Open workspace**. You can copy the code again from the event workspace.

## Phone 2: join the same event

1. Connect to the **same server URL** on the same Wi-Fi.
2. Sign in with **another** account.
3. Paste or type the six-character event code in **Join event** (case-insensitive) and tap **Join event**.
4. The event workspace loads, and the event membership is saved in SQLite. The lead will see the new member after refresh or automatic polling.

## Important distinctions

- **Create a shared event**: uses the Python backend, SQLite and a real invite code. It requires the server and internet/Wi-Fi permission.
- **Create an offline practice event**: the existing Android-only local practice feature. It does NOT generate a connected invite code.
- The provided existing `app-debug.apk` upload is the *old* binary. It is NOT a rebuilt v0.3 APK. Build a new one in Android Studio (`gradlew.bat :app:assembleDebug`) and install that one.
- The app and local server are hackathon/trusted-network demos. Do not deploy the HTTP service publicly or use it as a live emergency dispatch system.

## What was fixed

- Creating a connected event now sends `POST /api/event/create` and shows the returned code visibly instead of responding only to a tap.
- New codes use **exactly three uppercase ASCII letters + three decimal digits** (`AAA999` pattern).
- SQLite's `UNIQUE` constraint rejects duplicates, and the server automatically retries collisions.
- The event and the lead's membership are saved before success is returned.
- Joining uses `POST /api/event/join`; a second account can use the code, and repeated joins do not duplicate membership.
- Code appears again on the event workspace screen with a Copy button.
- Input/network/backend errors are displayed on the event setup screen itself.
- Server connections are properly closed, and other mutations are committed before their success response.
- Home and Team expose the shared-event flow even if no offline practice event exists.
- An **Open event page in browser** fallback is provided if an Android System WebView has issues.

## Checks already run

`cd server && python -m unittest -v test_server.py`: six backend tests passed. `node --check server/web/...` JS syntax verified, and `server/test_web_flow.js` passed against a running Python server with two distinct simulated clients. **An Android APK was not compiled or installed in this environment**; Android Studio device testing is still required.

## Rebuild Android APK

Open `MelaReady` in Android Studio; allow Gradle sync (JDK 17, Android SDK 36); use **Build > Build APK(s)** or:

```powershell
.\gradlew.bat :app:assembleDebug
```

New APK path: `app/build/outputs/apk/debug/app-debug.apk`. If the build fails, inspect the first real Gradle compiler error and confirm SDK 36 and the Gradle dependencies are installed.
