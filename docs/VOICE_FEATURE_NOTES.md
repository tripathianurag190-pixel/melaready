# Team voice clips design

The app records `.m4a` files with Android `MediaRecorder` (AAC at 24 kbps) for up to 30 seconds; users must explicitly send them. The API accepts audio/mp4, audio/webm or audio/ogg base64 JSON payloads up to 320 KB and stores binary in a `voice_clips` table on SQLite or PostgreSQL. Record IDs are UUIDs. Members get metadata with `/api/voice?event=ID`; actual bytes require a separate authenticated request to `/api/voice/file?id=ID`.

Voice routes:

- `POST /api/voice/upload` with `{event, mime, duration, audio: BASE64}`
- `GET /api/voice?event=EVENT_ID`
- `GET /api/voice/file?id=CLIP_ID` with `Authorization: Bearer TOKEN`
- `POST /api/voice/delete` with `{id: CLIP_ID}` (sender or team lead only)

No URL exposes the authentication token; clips are not publicly downloadable. TLS protects requests to Render. This is **not** end-to-end encryption: the backend and database can access stored clips. For sensitive content, add a retention period, consent flow, auditing, and end-to-end encryption before any real deployment.

Ringer silent mode does not always mute the Android media stream. Playback uses `STREAM_MUSIC` only when a user taps Play. If the ringer is silent, vibrating, or media is muted, native UI shows a warning and links to sound settings. It never raises volume or overrides Do Not Disturb. New-message background alerts are **not** implemented; the user must refresh the clip list.
