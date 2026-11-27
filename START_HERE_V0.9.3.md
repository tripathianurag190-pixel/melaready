# MelaReady v0.9.3 — role-separated rehearsal

## Start local (Windows)
1. Stop v0.9.2 with Ctrl+C. Keep its folder and database as backup.
2. Extract the ZIP to a new folder. Run `START_V093_LOCAL_WINDOWS.bat` from the MelaReady folder. It uses a new local SQLite training database, not Neon.
3. Open http://127.0.0.1:8765/ to see Event Authority, Team Member and Public Assistance. The launcher also opens the staff help desk.
4. Local fictional accounts: `coordinator@example.test` and `staff@example.test`; both use `TrainingOnly29!`. Do not use those passwords for live accounts.
5. At Authority sign-in, register a new fictional organisation or use the demo coordinator. Create an event to obtain a six-character private invite. Staff register/sign in with their own password; join using the invite plus optional PIN if configured.
6. In the help desk, select the event and confirm the creator's account password. Open the **Team & security** tab to set/change/remove a six-digit joining PIN. The PIN is optional, hashed on the backend, and never returned by the API. Existing members need not rejoin.
7. Open **Public QR** to configure the help desk and generate the separate public link. Open it in a separate browser profile. The QR never contains the private invite.
8. Public demo: use a fictional name and a ten-digit number beginning with 0, e.g. `0000000002`; request and enter the displayed OTP. No SMS is sent. Submit fictional help requests; **My requests** lists references/status. **Profile** shows the fictional contact. End session and verify the same fictional number in the same browser profile/event to recover references. Different browsers cannot recover another demo visitor's references from just the phone number. Closing a private browser may clear the recovery key.
9. Authority **Public requests** assigns the case; Team member **My assignments** acknowledges it; authority resolves after simulated verified follow-up. Actual missing-person assistance requires authorised human responders and official procedures. Never enter real child details into this prototype.

## Live deployment later
- Back up the repository and database. Push source only; do not upload `.env`, SQLite training DB, real contact data, keystores or secrets. Keep `DATABASE_URL` in Render environment variables.
- Use a separate demonstration deployment / database where possible. Production SMS is disabled by default. Keep `HELP_OTP_MODE=demo` only for a controlled synthetic rehearsal, not for real visitor data. `HELP_OTP_MODE=twilio` requires an authorised administrator to configure real SMS verification and consent/retention/privacy review. Only successful real SMS verification permits same-number history across browser/device; the lookup is event-scoped and never by reference number alone. Real SMS provider was mocked in tests; it was not contacted. Real detailed child case collection is not enabled.
- Server's additive startup schema creates `event_join_pins` and `organisation_profiles`. Existing event IDs, members, case records and invite codes remain unchanged. PostgreSQL migration was not run against Neon here; test it on staging first.
- Existing Render production app address remains `https://melaready-api.onrender.com`. Android uses this fixed HTTPS address; deploy compatible backend before device testing. Staff join PIN input is included in Android source; authority security/PIN management opens the protected web help desk. Public QR opens the public web portal in the Android app.

## Validation and limitations
27 Python backend integration tests passed on local SQLite. All inline JavaScript syntax checked. Browser click-through blocked by Chromium environment policy (ERR_BLOCKED_BY_ADMINISTRATOR). Android build, live SMS, live Render and Neon migrations not verified. The account registration role is an interface choice and event owner status is enforced server-side; it does not establish official authority credentials. Some new labels are English-first, with existing Hindi translations preserved; full bilingual UI audit remains pending.
