# MelaReady v0.9 — Organisation + Public Help prototype

**29 November rehearsal.** Based on the working v0.8.1 source. No existing cloud data was accessed or modified. No APK is included; build the Android source after deploying the backend.

## 1. Fast rehearsal — Windows, no cloud credentials

1. Extract the complete project ZIP. Open the `MelaReady` folder.
2. Install Python 3 if needed. Double-click `START_V09_LOCAL_WINDOWS.bat` (installs the QR dependency if necessary). Alternatively, in this folder run `python -m pip install "qrcode[pil]>=7.4,<9"`, then `python server/run_v09_demo.py`.
3. The launcher uses an isolated local SQLite database and creates a training event, coordinator and staff account. It removes DATABASE_URL from its own process and never sends SMS. Keep the console open. It prints the new URLs and private code.
4. In the browser sign in to the help desk as `coordinator@example.test` with password `TrainingOnly29!`. Use the same account password to unlock creator controls. A single QR and public URL appear. Use the public URL in a separate private window on this computer.
5. Public portal: choose **Fill demo contact**, then Request OTP, then enter the newly displayed **six-digit demo OTP**. The number is fictional (`+910000000001`); no real SMS. Submit **Family assistance** or **General help**, choose a broad area, and save. A reference number and status appear.
6. Return to owner desk and Refresh cases (also polls every 5 seconds). Assign the request to **Demo Staff**. Open a separate browser session to the help desk; sign in `staff@example.test`, password `TrainingOnly29!`. Acknowledge the assigned case. The staff view does NOT contain the visitor's phone/name. Owner resolves after confirming authorised follow-up; public visitor sees status change.
7. Show Help Desk information and Emergency contacts. These two information options are intentionally accessible even without OTP. Immediate danger should be handled by authorities or the physical help desk; never delay urgent help for verification.
8. Back in team workspace `http://127.0.0.1:8765/` you can demonstrate original create/join, tasks, voice, SOS, etc. Team joining requires sign-in plus the existing six-character code (3 letters + 3 digits), not a staff QR.

Local QR points to localhost. It cannot open on a different phone. Use Render staging deployment for physical QR scanning. The Android source is configured to the existing Render HTTPS domain, not the local launcher. Do not use the local training passwords or fictional data as real public accounts.

## 2. Render staging/deployment (only after local testing)

Use a separate staging service/database or make a database backup and branch first. Do not overwrite your current working deployment blindly. The server folder has additive migrations; existing events/users are preserved in local regression tests. Neon migration has not been executed here.

Upload the updated `server/` folder and root `requirements.txt` together to your GitHub repository (not the database, `.env`, or secrets). The start command remains:

```
python server/server.py --host 0.0.0.0 --port $PORT
```

Build command: `pip install -r requirements.txt`.

On Render set these Environment variables:
- `DATABASE_URL`: the existing Neon connection string (secret; do not commit). Use a test branch/database for rehearsal if possible.
- `PUBLIC_BASE_URL`: the actual HTTPS domain of this deployment, e.g. `https://melaready-api.onrender.com` if updating the existing service.
- `HELP_OTP_MODE`: `demo` for a supervised synthetic-data rehearsal. Default `disabled` if unset. Demo accepts only the fictional number and never sends SMS.

Redeploy. Check `/health`: version 0.9.1 and database `postgresql` expected. Sign in at `/`, create a new training event, open **Public Help Desk**. Confirm owner password, set a general help desk label, enable public help. Scan the displayed QR with a phone camera; it opens `/help?key=...` on the HTTPS deployment. This key is separate from the private staff invite code. Use the fictional contact only.

## 3. Android

Open the complete `MelaReady` project in Android Studio and sync Gradle. Build > Make Project, then Run on your test phone. Native UI removes staff QR scanner and QR invite display. Staff invite copy/share now sends only the code. Public Help Desk button opens the hosted control page in the phone browser (separate sign-in; no session token in URL). The existing event dashboard shows a pending public-help banner and optional foreground high-priority notifications. Enable alerts in the dashboard. Actual notification behaviour follows OS permission, sound and Do Not Disturb. Background Firebase push and escalation are not implemented. Build has NOT been verified in this environment (Android SDK unavailable).

## 4. Real OTP and public deployment — not required for the hackathon

A real SMS provider account and credentials are needed. The backend has a Twilio Verify integration path, but no real SMS delivery has been tested. Ask an authorised adult organisation administrator/mentor to configure and validate it, including India SMS requirements, privacy, consent and spend/rate limits. Provider docs: https://www.twilio.com/docs/verify/api ; Verify service SID plus API key SID/secret go in Render Environment only (`TWILIO_VERIFY_SERVICE_SID`, `TWILIO_API_KEY_SID`, `TWILIO_API_KEY_SECRET`). Use `HELP_OTP_MODE=twilio` only after review and testing. OTP confirms control of a phone number, not identity, truthfulness or child-parent relationship.

For a controlled pilot: use adult contact name + phone only with consent; no child's name, photo, address or precise whereabouts in public requests. A physical staffed help desk must remain available for children, people without a phone and emergencies. Trained staff and appropriate authorities handle identity verification and any reunification outside this prototype. No public missing-child list, open search or rescue/dispatch guarantee. Official assistance: 112, child helpline 1098. Do not test real calls or real missing-child cases in a demo.

## 5. Security implemented / limits

- Existing staff auth uses salted PBKDF2 password hashes and bearer sessions; owner-only endpoints validate membership and creator identity. Creator password confirmation issues a separate 10-minute proof bound to event, account and staff session. Public portal setup, contact viewing, assignment, code rotation, and configured-event edit/lock/archive require proof. Unconfigured legacy event settings retain prior owner-only checks. This is step-up password authentication, not MFA.
- Visitor tokens are scoped to event and contact, expire after one hour, cannot authenticate as staff. Code verification expires in five minutes; attempts and sends are limited. Verification is mandatory for requests, not for emergency information. The public URL contains no private invite code. Old APKs can still read old staff QR codes; use v0.9 UI and rotate the code for the demonstration.
- Verified adult contact information is event-scoped, retained up to seven days for follow-up; repeat verification within retention reopens prior requests. Owner can view contact information after step-up; assigned staff get category, general zone and status only. No child PII fields. The number is stored as contact data, NOT a password hash. Scheduled cleanup removes expired records while the service runs; backups and provider retention need a separate approved policy. In demo, only fictional data is accepted. No independent encryption-at-rest audit, identity check, distributed anti-abuse system, or production security audit was performed. OTP reduces spam but does not prevent all abuse.
- Event owner can enable/disable public help, lock staff joining, rotate code, rename/archive event, assign a case, and resolve after assigned staff acknowledges and confirms follow-up. Public status updates are polled. The app does not track visitors' locations or make official emergency calls.
- Existing web UI and new screens include English/Hindi labels; server errors, some dynamic statuses and user-entered content can remain English/original language. Final Android localization audit and device testing remain necessary.

## 6. Test status

Run `cd server` then `python -m unittest test_server test_v07 test_public_help` in a local environment without DATABASE_URL. 16 original + 4 new HTTP tests passed on isolated SQLite, including simulated OTP, event isolation, permissions, rotation, retention and case assignment/resolution. Twilio calls were mocked. JavaScript syntax checks passed. Browser localhost navigation was blocked by the runner's administrator policy, so full click-through UI test is still pending. No real cloud deployment or live SMS was attempted. Build and test the native app in Android Studio. This is a hackathon prototype, not a production public emergency system.
