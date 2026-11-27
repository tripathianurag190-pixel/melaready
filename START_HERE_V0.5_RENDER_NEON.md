# MelaReady v0.5 – Create / Join Events + Render / Neon deployment

This package uses your original MelaReady v0.4 project as its base, preserving Android Home, Team, Practice, Map, Help and the shared web workspace. No APK is prebuilt; Android Studio must compile the modified source.

## What was fixed

* `requirements.txt` now exists at **repository root** so Render's build command succeeds when Root Directory is blank.
* `server/server.py` automatically uses **Neon PostgreSQL when `DATABASE_URL` is set**; without it, the same server uses SQLite for local development.
* Event creation, user registration, joining, tasks, reports and location snapshots use the original API routes, with a PostgreSQL compatibility adapter.
* New invite codes are `AAA999` (3 uppercase A-Z characters followed by 3 numbers). Codes are reserved atomically by the database with a UNIQUE constraint.
* Native Android Create Event bypasses JavaScript; success and error state appear on the same screen.
* `/health` verifies the database connection and reports `postgresql` or `sqlite`.

## Files you MUST upload to your connected GitHub repository

Your Render screenshot showed `ERROR: Could not open requirements file: ... 'requirements.txt'`. Fix the repository structure first.

Upload the **contents inside** the `MelaReady/` folder so the **GitHub repository root** contains:

```
requirements.txt
.python-version
server/server.py
server/web/index.html
app/build.gradle.kts
app/src/main/...
gradlew.bat
```

Do **not** upload only the zip file or the outer `MelaReady` folder as a single nested directory. If you upload just backend files, use the accompanying `MelaReady_v0.5_Backend_Deploy_Only.zip` whose contents are already correctly laid out.

## Render existing Web Service configuration

1. Open Render > melaready-api > Settings.
2. Root Directory: **leave blank** if `requirements.txt` and `server/` are in repository root.
3. Build Command: `pip install -r requirements.txt`
4. Start Command: `python server/server.py --host 0.0.0.0 --port $PORT`
5. Render > Environment: add `DATABASE_URL` containing the private Neon **PostgreSQL connection string**. Do not add it to a file checked into GitHub.
6. Deploy > Manual Deploy > Deploy latest commit (or deploy automatically on GitHub push).
7. Visit `https://YOUR-RENDER-SERVICE.onrender.com/health`. Expect `{ "ok": true, "version": "0.5.0", "database": "postgresql" }`.
8. On the Render service logs, `POST /api/event/create` should show HTTP 201 when an event is created.

Render supports setting your Python version with `.python-version`; we set `3.12` at repository root. Your actual Render domain is shown on your service dashboard.

**Important:** If `DATABASE_URL` is absent, the server starts in SQLite mode. Render's temporary filesystem means created events may disappear when the service restarts. Use Neon before claiming data persistence.

## Android Studio

1. Open the `MelaReady` folder in Android Studio and sync Gradle.
2. Build > Rebuild Project, then Run app (uninstall the older APK if necessary).
3. Open Home > Create a shared event. Confirm **LIVE EVENT SETUP · V0.5** is shown (older app versions will not contain the fix).
4. Enter the real Render HTTPS URL, without `/health` at the end, e.g. `https://YOUR-SERVICE.onrender.com`.
5. Tap `1. Check backend connection`; the screen should say **DB: postgresql**.
6. Create an account with a new email/password or sign in; enter event name and venue; tap Create Event.
7. Read the generated event code on the **EVENT CREATED / JOINED** panel, copy it, and join from a second account.
8. Tap Refresh my events. The same event remains on the cloud database after restarting the app. The advanced WebView workspace is a separate sign-in.

For offline local testing, run `python server/server.py --host 0.0.0.0 --port 8080` with `DATABASE_URL` unset. An emulator uses `http://10.0.2.2:8080` and a phone on the same Wi-Fi uses the laptop LAN IP.

## Run tests on your computer

```
cd server
python -m unittest -v test_server.py
```

For the browser workspace test: start the local server in a second terminal, then run `node server/test_web_flow.js 127.0.0.1 8080` from the project root.

## Security and limitations

* Demonstration/hackathon code, **not** a reliable emergency response platform. Render free instances can sleep and incur cold starts. They must not be used for real-time SOS dispatch.
* Invite codes have ~17.5 million possibilities; they are a convenience join mechanism, **not a security boundary**. Authorized logged-in users can join by code; do not expose sensitive personal locations without consent.
* Keep Neon URL secret, use a **private** repository if convenient, and do not commit `.env` or SQLite files. Protect accounts and provide a privacy policy before using with members of the public.
* This API uses a basic Python `ThreadingHTTPServer` demo implementation, not a security-audited production server; add robust abuse limits, monitoring and security review for real use.
* PostgreSQL integration is coded but was **not live-tested against your personal Neon instance** because no connection string was supplied (and should not be shared). The SQLite API tests and PostgreSQL SQL translation tests have passed.
* Android SDK is unavailable in this environment. The native APK **has not been compiled or emulator-tested here**; compile it inside your Android Studio.
