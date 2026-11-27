# MelaReady v0.9.1 — 29 November rehearsal update

## What changed
- Existing Kotlin/Compose app and Python backend retained. Staff sign in and join using only the private six-character code (ABC123 format). The leader generates the single visitor QR after password confirmation.
- Public Home entry in Android: QR scan (ZXing) or paste the trusted Render public URL. The same portal is displayed inside an Android WebView, without a staff account. Only the configured HTTPS host and `/help?key=...` path are accepted. Browser access requires no installation.
- Six-digit random server-generated training OTP, displayed in the portal, not sent by SMS. Valid for five minutes, 30-second resend interval, maximum three wrong attempts per challenge. Each new verified demo session has isolated synthetic records. A refresh or new demo login can lose access to the previous session; keep the demo tab open. Real SMS remains disabled unless configured by an authorised administrator.
- Four public sections: help desk / guidance, official emergency contacts + non-urgent first-aid guidance request, family reconnection, general assistance (lost belongings, accessibility, water/washroom, event guidance). Public help desk and emergency numbers do not require verification.
- Training family report: fictional name beginning `Demo `, approximate age, relationship, broad last-seen area and time, verified fictional contact, optional 150-character description. Staff can register a fictional found-person intake. These detailed fields are deliberately training-only; real cases must use authorised in-person procedures. Do not enter actual child or visitor data in demo.
- Owner case dashboard includes priority ordering, counts, limited private contact and training details, assignment, acknowledgements, verified resolution and timestamped case history. Basic duplicate handling and in-process request limits. Staff see assigned case category, broad zone and status, not contact or detailed personal fields. The public portal shows only the current visitor's own case status, reference and history. No public search or map of missing people.
- Existing Android dashboard foreground notification indicator retained. Background push, guaranteed delivery, distributed rate limits, comprehensive translations, interactive facility maps, and production security review are not completed.

## 1. Local Windows demo (recommended first)
1. Extract ZIP. Open `MelaReady` folder. Double-click `START_V091_LOCAL_WINDOWS.bat`. Or run `py -3 -m pip install "qrcode[pil]>=7.4,<9"` and `py -3 server/run_v09_demo.py`.
2. The launcher creates an isolated SQLite training database; it removes DATABASE_URL from its process. It prints local URLs and private invite code. Keep its window open.
3. On the owner desk, sign in as `coordinator@example.test`, password `TrainingOnly29!`. Re-enter the password to unlock creator controls. The training event has a public QR configured. Open the printed Public Help URL in a separate browser window on the SAME computer. Localhost cannot be scanned from a different phone.
4. Click Fill demo contact, Request OTP, enter the random six-digit code shown on screen. The synthetic phone is `+910000000001`. No actual SMS is sent. Do not enter actual personal information.
5. Choose Family assistance. Example: Demo Child; age 8; Child; Entry gate; 11:30; description `Fictional: blue shirt, near entry gate`. Submit. Reference and OPEN status appear.
6. Owner: refresh requests, assign to Demo Staff. Open another browser session and sign in as `staff@example.test`, same training password. Acknowledge. Owner then resolves after confirming simulated follow-up. Public request status refreshes every five seconds. Staff may also demonstrate the found-person training form.
7. Close all training tabs and stop the launcher (Ctrl+C) when finished. No real emergency calls or searches in demo.

## 2. Deploy backend to Render after local test
Prefer an isolated staging Render service and separate Neon test database/branch. Back up existing data before changing your deployed app. No cloud service was changed by this update. Copy updated `server/` and root `requirements.txt` into the existing repository (keep `.git`, avoid overwriting secrets). On Render:
- Build: `pip install -r requirements.txt`
- Start: `python server/server.py --host 0.0.0.0 --port $PORT`
- `DATABASE_URL`: secret Neon test database connection string (never commit).
- `PUBLIC_BASE_URL`: actual HTTPS address of the staging deployment.
- `HELP_OTP_MODE=demo`: only for controlled fictional-data testing. Default is disabled. Real SMS needs a separately approved configuration; no live OTP delivery has been verified.
After deploy, check `/health` for version `0.9.1` and `postgresql`. Create a fresh fictional training event and staff account, unlock the owner, configure and enable the public portal, and scan the QR from a phone. Verify the staff code never appears in the public URL. Keep demo service separate from real visitors and switch demo off when done.

## 3. Android Studio and APK
1. Open the extracted `MelaReady` folder, not just `app/`. Sync Gradle with JDK 17 and Android SDK 36. The new QR scanner dependency is `com.journeyapps:zxing-android-embedded:4.3.0`.
2. Default host is `melaready-api.onrender.com`. If you deploy to a different staging host, change `PublicHost` in `app/src/main/java/com/tripathitechnologies/melaready/ui/PublicHelpScreen.kt` and the `server` URL in `ui/ServerEvents.kt` to your actual trusted staging HTTPS host before building. Check other existing hard-coded Render links for any staff web fallback.
3. Build > Make Project and Run on a physical device. From Home choose Public Help. Allow camera when scanning, or paste the leader's public HTTPS URL. No staff account needed. Test the complete demo flow. Check Hindi labels and foreground notification permissions.
4. Build > Generate App Bundles or APKs > Generate APKs, or on Windows `gradlew.bat assembleDebug`. APK expected at `app/build/outputs/apk/debug/app-debug.apk` if compilation succeeds. No new APK is bundled; Android SDK was not available here and this build is unverified.

## 4. GitHub after testing
In the existing repository working directory, copy updated files from the extracted folder (preserve `.git`), review `git status` and `git diff`. Stage only intended source and docs. Do not commit `.env`, credentials, database files, keystores, `local.properties`, APKs, or build output. Then commit and push to your existing branch:
```
git add app server requirements.txt README.md START_HERE_V0.9.1.md START_V091_LOCAL_WINDOWS.bat .gitignore
 git status
 git commit -m "MelaReady v0.9.1 public help and training workflow"
 git push
```
No GitHub push or Render redeployment was performed here.

## 5. Verified status and limitations
- 23 automated Python tests passed on isolated SQLite: 16 legacy, 7 public help/security tests (random OTP, expiry/attempts handling, synthetic session isolation, protected owner controls, case timeline and assignment/resolution, duplicate request, staff-only found-person intake, retention and mocked SMS).
- HTML JavaScript syntax checked with Node; no duplicate HTML IDs. Full browser smoke test attempted, but the Chromium runner blocked localhost navigation (`ERR_BLOCKED_BY_ADMINISTRATOR`). Optional script `server/smoke_browser_v091.py` can be run on a normal machine with Playwright and Chromium installed.
- Android source and Gradle configuration updated; build, device QR scanner, WebView, live Neon migration, cloud deployment, real SMS and background notifications are unverified or pending. Retention cleanup applies to live database records (up to seven days); backups and provider retention require separate review. Demo OTP is not identity or phone ownership verification.
- No app should replace official emergency services. Emergency information remains accessible without OTP. For actual missing children, use trained authorised personnel and relevant authorities; the prototype does not perform identity checks, reunification, dispatch, or public tracking.
