# MelaReady v0.6 — one-step-at-a-time deployment checklist

## Prepare safely

1. Back up your current v0.5 project. Open the extracted v0.6 `MelaReady` folder in Android Studio as a *new* project.
2. Your live Render URL is `https://melaready-api.onrender.com`, but new voice endpoints will **not** work until the updated backend is deployed. Do not put your Neon `DATABASE_URL` in GitHub or your Android source.
3. The source zip and backend-only zip are supplied separately; the backend-only zip does not replace your Kotlin app.

## Upgrade the existing Render service (no new cloud account needed)

1. In your existing public GitHub `melaready` repository, replace `server/server.py` with the v0.6 file.
2. Replace `server/web/index.html` with the v0.6 file. It adds the voice interface and fixes the `createEvent` DOM-collision bug.
3. Ensure `requirements.txt` remains at GitHub repository root and still contains the psycopg binary dependency.
4. Render should automatically redeploy your existing `melaready-api` service. Keep `DATABASE_URL` only in Render Environment Variables.
5. Verify `https://melaready-api.onrender.com/health` returns `"version":"0.6.0"` and `"database":"postgresql"`. Existing event records stay in Neon; `CREATE TABLE IF NOT EXISTS voice_clips` adds one table.
6. Open the browser workspace, sign in, open a joined event and check the **Team Voice Clips** panel. Browser microphone permission is required to record.

## Upgrade Android Studio

1. Open the extracted `MelaReady` v0.6 project (`settings.gradle.kts` at root). Wait for Gradle sync.
2. Run on your Pixel 10 Pro emulator or a physical Android phone. When prompted, allow microphone permission only if you want to record.
3. In **Create a shared event**, enter your Render HTTPS URL. Sign in with the account already created on your live server; do not create duplicates.
4. Select your previously created event (or create a new one); then scroll to **Team voice messages**.
5. Tap **Record voice**, **Stop recording**, then **Send clip**. On the second account, open the same event and tap **Refresh clips → Play**.
6. If the device is silent/vibrating or media volume is zero, the screen shows a warning and an **Open sound settings** button. The app does not force media volume, disable Do Not Disturb, or auto-play clips on another device.

## What is protected

- Passwords use unique salts with PBKDF2-HMAC-SHA256 and are never returned by the API.
- Session tokens are stored as hashes in the backend; the Android client retains its token in memory rather than plain SharedPreferences.
- Clips are readable only with a bearer token for a member of that particular event.
- The sender or team lead can remove a clip; maximum 50 voice clips/event and 320 KB/clip.
- Public internet access uses HTTPS; local emulator testing permits http://10.0.2.2 only.

## Limitations / next milestone

- Android APK has not been compiled in this packaging environment; compile and device-test it in Android Studio.
- Backend tests are local using SQLite and simulated audio headers; verify real microphone recording and playback on two devices before demonstration.
- Neon PostgreSQL migration has not been executed against your live credentials here; deployment must be verified in your Render dashboard.
- Real background notifications, push-to-all, quiet-hours/DND behavior and background audio require Firebase Cloud Messaging, user notification consent, reliable hosting and explicit end-to-end tests. No guaranteed emergency broadcast is included.
