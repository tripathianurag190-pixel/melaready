# MelaReady v0.8.1 — Organised Event Workspace

This is a UI/navigation update built from the user's v0.8 source. It does **not** delete or change existing event data, rename API endpoints, or require a Neon migration.

## Android UI changes
- **Event overview:** event identity, cloud data, member/open-task/SOS counts, and shortcuts.
- **Dedicated event categories:** Team, Tasks, Reports, Preparation, SOS, Location, History, and creator-only Settings.
- **Top-level tabs:** Event, SOS, Voice, Profile. The separate Voice and Profile functions are retained.
- **Team:** select a member, save role/zone (creator only), inspect dated event activity (creator only).
- **Tasks:** select assignee directly on the Tasks screen; assign and advance tasks.
- **Preparation:** shared checklist followed by dated drill logs.
- **Safety:** SOS is more visible but still **event coordination only**; it does not contact emergency services or provide guaranteed push notifications.
- **Language:** new navigation labels, summaries, and validation prompts have English/Hindi text; user-entered content and some server errors are not automatically translated.
- **Connection:** the production HTTPS URL is already configured in the existing v0.8 app; manual server IP setup is not needed.

## Open and test in Android Studio
1. Unzip and open the **MelaReady** directory containing `settings.gradle.kts` (File > Open).
2. Select your Pixel 10 Pro emulator, then **Build > Make Project**. Report any Kotlin/Gradle build errors.
3. Run the app, sign in, and use an existing event. Test Event > quick actions > Team, Tasks, Reports, Preparation, SOS, Location, History, and Settings.
4. With a second member account, verify creator-only controls are not visible and are rejected by the backend.
5. Test new QR scan, voice playback, language switch, manual SOS test, and notification permissions on two devices.

## Optional web UI update
The included `server/web/index.html` has the same organized section navigation. A separate ZIP contains only this website file for GitHub/Render. Do not redeploy the backend unless you want the new web layout.

## Verification
- Python backend unittest: 16 passing.
- Web HTML JavaScript syntax: passing.
- Browser fixture: 11 sections, owner-only settings, English/Hindi labels, and mobile/desktop renders verified with mocked event data.
- Android source syntax reviewed; a full Gradle build **was not possible here** because the Gradle distribution download is unavailable in this environment.
- No production Neon/Render changes have been performed from this project.

This is a hackathon preparedness and team-coordination prototype, not a public emergency-response service.
