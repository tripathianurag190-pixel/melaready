# MelaReady v0.9.2 — local training update

## Start on Windows
1. Stop v0.9.1 with Ctrl+C. Retain the backup. Extract this full ZIP to a NEW folder.
2. Open MelaReady and double-click START_V092_LOCAL_WINDOWS.bat. This starts a fresh isolated SQLite training database (no Neon connection, no SMS). Existing v0.9.1 data is not migrated. The training event is reused across restarts of this version.
3. Coordinator login: coordinator@example.test / TrainingOnly29!. Select training event and unlock creator controls with the same training password. Copy public URL and open in a separate browser profile or private window.
4. Enter a fictional name, e.g. Practice Visitor. Enter a synthetic 10-digit number beginning with 0, e.g. 0000000002. +91 is added automatically. Do not use real numbers or personal data. Accept adult-contact declaration and consent. Request the random six-digit training OTP and enter the displayed code. No SMS is sent. The request button locks during processing; resend countdown is 30 seconds. Real SMS mode remains separate and disabled by default.
5. Family assistance: fictional name (no Demo prefix needed), age, relationship, area, date, tap an hour on the clock, select minute/AM/PM or mark approximate/unknown, optional 150-character description. Submit, check reference format FAM123456 and status. Owner assigns, staff@example.test acknowledges, owner resolves simulated follow-up.
6. End public session, enter the SAME fictional phone and verify again in the SAME browser profile, same event and origin. A browser-held random recovery key restores prior training cases. Different browser/storage or different number has a separate identity; clearing storage or closing a private window can lose the recovery key. Demo OTP alone is never treated as proof of phone ownership. Old v0.9.1 references are not rewritten.
7. Do not deploy demo data or credentials to a live public service. Stop the local server after rehearsal. Real cases go to authorised staff and official services. Emergency contacts remain available without OTP.

## What changed
- Button press animations, busy spinner, repeat-click guard, inline feedback; adult and consent controls enabled after name/phone validation; OTP verification button requires six digits; resend countdown.
- Full-width description field, clock-style hour dial, exact minute and AM/PM selectors, date, now, approximate/unknown time; applied to visitor and staff found-person forms.
- Fictional names no longer require Demo prefix; numbers starting with 0 are accepted as synthetic only. New reference codes: FAM, GEN, MED, FND plus six digits. DB uniqueness enforced for active stored records. Public reference alone grants no data access.
- Private same-browser history recovery after training OTP, with independent recovery credentials for each event and number. Staff case view remains restricted.
- Open help desk provides feedback and scrolls to assigned requests; no accidental owner unlock reset when opening the same event.
- Android version 0.9.2 uses the trusted portal WebView with DOM storage for training recovery. No compiled APK included.

## After local testing
Use the v0.9.1 guide for GitHub/Render/Neon/Android Studio steps, substituting the v0.9.2 source and new health version. Prefer a separate protected staging deployment and Neon test database. Demo mode only for controlled fictional rehearsal. Do not commit database files, .env, credentials, keystores, local.properties or build outputs. No live deployment, SMS verification or Android build was performed here.

## Validation
24 Python tests passed on local isolated SQLite, including recovery and separate-browser isolation, reference format, synthetic number enforcement and date validation. Existing 16 regression tests pass. Node JavaScript syntax and HTML duplicate IDs checked. Browser click-through and Android compilation still require verification. Real SMS, background push and production safety review are pending. English/Hindi legacy UI retained; new clock and feedback strings are partly translated, not fully localisation-audited.
