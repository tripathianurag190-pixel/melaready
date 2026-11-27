# MelaReady v0.7 — Owner controls, SOS & event activity

This release is based directly on the MelaReady v0.6 Android Studio + Python project. **Deploy the v0.7 Python backend first** before using the new Android controls.

## Architecture

- Android Studio: Kotlin + Compose (Android SDK 36, JDK 17)
- Python server: `server/server.py` (`python server/server.py --host 0.0.0.0 --port $PORT` on Render)
- PostgreSQL database: Neon, using `DATABASE_URL` set privately in Render
- SQLite: local fallback for demos and automated tests
- Public server URL (existing user deployment): `https://melaready-api.onrender.com` — must be tested after deploying new code; not part of the archive's configuration secrets

## Deployment — keep existing data

1. Back up the Neon project/database before deployment (recommended for any migration).
2. In the existing public MelaReady GitHub repository, replace `server/server.py` and `server/web/index.html`, and add the new tests. Keep `requirements.txt` at repository root. NEVER commit `.env`, `DATABASE_URL`, credentials or local `.sqlite3` files.
3. Render: service `melaready-api` → Deploy latest commit. Keep Root Directory blank if the repository root contains `server/` and `requirements.txt`.
4. Render build command: `pip install -r requirements.txt`; start command: `python server/server.py --host 0.0.0.0 --port $PORT`.
5. Check `/health` and verify version **0.7.0** and database **postgresql**. Existing event codes, users, voice clips, tasks, reports and membership remain in place. Schema migration is additive and rerunnable. Older reports cannot always recover their original reporter identity.
6. Open v0.7 Android Studio source separately; run Gradle sync/build on your computer, install on emulator, and log in. Keep the original v0.6 project as a backup for side-by-side testing.

## Scope of new features

- **Creator ownership:** the authenticated **original event creator** is the only account permitted to change event name/venue, join lock, archival status, roles/zones, task assignments, checklist completion and drill records, and to acknowledge/resolve an event SOS. All checks run on the Python server, not merely by hiding buttons.
- **Member contributions:** joined members can submit their own incident reports, acknowledge their assigned tasks, voluntarily record/send voice clips, opt in to a five-minute location snapshot, or send an event SOS. Only the voice sender or event creator can delete a voice message. Members cannot silently change ownership.
- **History & timestamps:** server Unix timestamps for task creation, member joins, reports, voice uploads, SOS actions, checklist and drills; the web and Android UI format them into local date/time. Event-wide activity history shows authenticated actions. Only the creator can inspect a selected member's in-event activities/tasks/reports/voluntarily sent voice clips.
- **SOS:** in-app event alert with OPEN → ACKNOWLEDGED → RESOLVED and cancellation by sender/creator. Creator-only acknowledgement and resolution, 30-second duplicate prevention, dated history. Event membership controls access. **It is not an emergency call or push notification and does not contact 112, police, ambulance or firefighters.** Call emergency services directly if needed.
- **Location:** opt-in snapshots that expire after five minutes, manually refreshed native GPS, approximate location points on the web map, links to OpenStreetMap. No background tracking or silent GPS activation. Opening a map link sends coordinates to that external provider.
- **Readiness and drill records:** owner-managed shared checklist and dated shared drill notes; local offline practice remains available on the device. This release does not automatically synchronize private offline practice records to the online event.
- **Bilingual experience:** Hindi/English labels for main Android screens and additional event controls; an in-web language toggle translates the main new sections. Some error text and legacy strings still appear in English.
- **Profile:** phone/contact sharing controlled by member opt-in, JPEG profile photos capped at 75 KB and accessible only to members of the same event. Phone is never shown to others unless sharing is enabled.
- **Security:** salted PBKDF2 password hashes; bearer session tokens hashed on the server and kept in RAM by Android; HTTPS for deployed host. Voice content is **not end-to-end encrypted** and remains accessible to the backend and authorized joined members.

## Tests completed locally

Run from `server/`:

```bash
python -m unittest -q test_server.py test_v07.py
```

16 tests passed in the archive's development environment: v0.6 regression suite; creator-only changes; SOS status and member permissions; optional photo access and phone privacy; idempotent database migration and retention of old invite codes.

Browser smoke test (when Python server is running locally on port 8080):

```bash
node server/test_web_flow.js 127.0.0.1 8080
```

Browser JS syntax and create/join two-account flow passed locally. This environment cannot download the Gradle distribution, so Kotlin compilation and full emulator/device testing **are not verified**. No real Render, Neon or FCM account has been accessed or modified by the generated files.

## Suggested real-device test sequence

1. Install v0.6 and v0.7 separately for testing using a backup/emulator profile if desired (same application ID means installation of v0.7 replaces v0.6 on a given device).
2. Deploy backend v0.7 and verify `/health` first.
3. Sign up as creator A; create event and write down invite code. Sign up as B and join. Confirm B cannot edit event, archive, lock joining or assign roles.
4. A creates checklist item/drill/task; B sees it, acknowledges task, submits report and sends a voice clip. A loads B's member activity; B cannot access A's member-overview admin endpoint.
5. B sends in-app SOS; A sees it and acknowledges/resolves it. Verify B cannot acknowledge/resolve and outsider C cannot access event SOS. **Do not use a real emergency to test this.**
6. B explicitly shares location, sees the snapshot expire after five minutes, then revokes. Check poor-accuracy GPS is labeled with its accuracy.
7. B enables/disables phone visibility and uploads a picture; outsider C must not be able to download it.
8. Close/reopen apps, refresh, and verify server timestamps and stored event content. Exercise silent mode: voice messages play only when media volume/device policies allow; there is no forced playback.

## Limitations / next releases

- No Firebase Cloud Messaging, guaranteed alert notifications, or background audio autoplay.
- No live two-way walkie-talkie, verified emergency dispatch, or automatic authority integration.
- No end-to-end encryption of event audio and no formal security audit.
- No background member surveillance, ambient microphone recording or persistent tracking.
- Offline-local practice data does not automatically sync to a cloud event.
- Free Render hosting can sleep; do not use this prototype for real emergency coordination.
