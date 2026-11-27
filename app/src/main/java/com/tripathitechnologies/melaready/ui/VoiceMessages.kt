package com.tripathitechnologies.melaready.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.ceil

/** Shared event audio. Recording/playback happens only when the user explicitly taps controls. */
private data class TeamVoiceClip(val id: String, val sender: String, val duration: Int, val created: Long)

@Composable
internal fun VoiceBoard(eventId: String, baseUrl: String, bearer: String, hindi: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var voiceClips by remember(eventId) { mutableStateOf(listOf<TeamVoiceClip>()) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var pendingFile by remember { mutableStateOf<File?>(null) }
    var pendingDuration by remember { mutableIntStateOf(0) }
    var startedMillis by remember { mutableLongStateOf(0L) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playbackFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember(hindi) { mutableStateOf(if(hindi) "इस कार्यक्रम के सदस्यों को आवाज़ रिकॉर्ड करके भेजें।" else "Record, review and send clips to event members.") }

    fun startRecording() {
        if (recorder != null || busy) return
        val file = File(context.cacheDir, "melaready_voice_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(22050)
            r.setAudioEncodingBitRate(24000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recordingFile = file
            startedMillis = System.currentTimeMillis()
            recorder = r
            status = if(hindi) "रिकॉर्डिंग चल रही है… 30 सेकंड में रोकें।" else "Recording… Tap Stop within 30 seconds."
        } catch (e: Exception) {
            r.release()
            file.delete()
            status = (if(hindi) "माइक्रोफ़ोन उपलब्ध नहीं: " else "Microphone unavailable: ") + (e.message ?: "")
        }
    }

    fun stopRecording() {
        val r = recorder ?: return
        try {
            r.stop()
            pendingFile?.delete()
            pendingFile = recordingFile
            pendingDuration = ceil((System.currentTimeMillis() - startedMillis) / 1000.0).toInt().coerceIn(1, 30)
            status = if(hindi) "${pendingDuration} सेकंड की क्लिप तैयार है। भेजें या हटाएँ।" else "Clip ready ($pendingDuration seconds). Tap Send to share, or Discard."
        } catch (_: Exception) {
            recordingFile?.delete()
            status = if(hindi) "रिकॉर्डिंग बहुत छोटी थी या रुक गई। दोबारा प्रयास करें।" else "Recording was too short or interrupted. Please try again."
        } finally {
            r.release()
            recorder = null
            recordingFile = null
        }
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else status = if(hindi) "माइक्रोफ़ोन की अनुमति नहीं मिली। सेटिंग में अनुमति दें।" else "Microphone permission denied. Enable it in Android Settings to record."
    }

    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    EventApi.request(baseUrl, "/api/voice?event=$eventId", bearer = bearer)
                }
                val array = response.getJSONArray("clips")
                voiceClips = (0 until array.length()).map { index ->
                    val x = array.getJSONObject(index)
                    TeamVoiceClip(x.getString("id"), x.optString("sender", "Member"), x.optInt("duration", 0), x.optLong("created", 0))
                }
                status = if(hindi) "${voiceClips.size} टीम वॉइस क्लिप उपलब्ध हैं।" else "${voiceClips.size} team voice clips available."
            } catch (e: Exception) { status = (if(hindi) "आवाज़ क्लिप अपडेट नहीं हुई: " else "Cannot refresh voice clips: ") + e.message }
            finally { busy = false }
        }
    }

    LaunchedEffect(eventId, baseUrl, bearer) { refresh() }
    LaunchedEffect(recorder != null) {
        if (recorder != null) { delay(30_000); if (recorder != null) stopRecording() }
    }
    DisposableEffect(eventId) {
        onDispose {
            try { recorder?.stop() } catch (_: Exception) { }
            recorder?.release()
            player?.release()
            recordingFile?.delete()
            pendingFile?.delete()
            playbackFile?.delete()
        }
    }

    HorizontalDivider()
    Text(if(hindi) "टीम की आवाज़" else "Team voice messages", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    Text(if(hindi) "जुड़े सदस्य अधिकतम 30 सेकंड की रिकॉर्डिंग भेज और चला सकते हैं। यह अपने-आप बजने वाला आपात अलर्ट नहीं है।" else "Authenticated event members can send and play recordings up to 30 seconds. Playback is user-initiated; this is not an automatic emergency broadcast.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    val silent = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
    val mediaMuted = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
    if (silent || mediaMuted) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if(hindi) "फ़ोन साइलेंट/वाइब्रेट या मीडिया वॉल्यूम कम है। आवाज़ सुनने के लिए मीडिया वॉल्यूम बढ़ाएँ।" else "Your device is ${if (silent) "silent/vibrating" else "at zero media volume"}. Increase media volume if you cannot hear the clip.", color = MaterialTheme.colorScheme.onErrorContainer)
                OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }) { Text(if(hindi) "साउंड सेटिंग खोलें" else "Open sound settings") }
            }
        }
    }
    Text(if(hindi) "डू नॉट डिस्टर्ब और फ़ोन की सेटिंग का सम्मान किया जाता है। दूसरों के फ़ोन पर जबरन आवाज़ नहीं बजाई जाएगी।" else "Do Not Disturb and device rules are respected. MelaReady cannot guarantee sound or force playback on another person's phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            if (recorder != null) stopRecording()
            else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording()
            else askMic.launch(Manifest.permission.RECORD_AUDIO)
        }, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(if (recorder != null) { if(hindi) "रिकॉर्डिंग रोकें" else "Stop recording" } else { if(hindi) "आवाज़ रिकॉर्ड करें" else "Record voice" })
        }
        OutlinedButton(onClick = { refresh() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(hindi) "आवाज़ अपडेट करें" else "Refresh clips") }
    }
    if (pendingFile != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val file = pendingFile ?: return@Button
                busy = true
                status = if(hindi) "आवाज़ संदेश भेजा जा रहा है…" else "Sending voice clip…"
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            if (file.length() > 320_000) throw IllegalArgumentException("Audio too large; record a shorter clip")
                            val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                            EventApi.request(baseUrl, "/api/voice/upload", JSONObject()
                                .put("event", eventId).put("mime", "audio/mp4")
                                .put("duration", pendingDuration).put("audio", b64), bearer)
                        }
                        file.delete()
                        pendingFile = null
                        status = if(hindi) "टीम को आवाज़ संदेश भेज दिया गया।" else "Voice clip sent to event members."
                    } catch (e: Exception) { status = (if(hindi) "संदेश भेजने में समस्या: " else "Send failed: ")+e.message }
                    finally { busy = false }
                    refresh()
                }
            }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if(hindi) "${pendingDuration} सेकंड की क्लिप भेजें" else "Send ${pendingDuration}s clip") }
            OutlinedButton(onClick = { pendingFile?.delete(); pendingFile = null; status = if(hindi) "रिकॉर्डिंग हटा दी गई।" else "Recording discarded." }, enabled = !busy) { Text(if(hindi) "हटाएँ" else "Discard") }
        }
    }
    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (voiceClips.isEmpty()) Text(if(hindi) "अभी कोई क्लिप नहीं। रिकॉर्ड करें और भेजें।" else "No clips yet. Record one and press Send.")
    voiceClips.forEach { clip ->
        Surface(tonalElevation = 1.dp, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${clip.sender} · ${clip.duration} " + if(hindi) "सेकंड" else "seconds", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        busy = true
                        status = if(hindi) "आवाज़ लोड हो रही है…" else "Loading voice clip…"
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) {
                                    val bytes = EventApi.download(baseUrl, "/api/voice/file?id=${clip.id}", bearer)
                                    File(context.cacheDir, "melaready_play_${clip.id}.m4a").apply { writeBytes(bytes) }
                                }
                                player?.release()
                                playbackFile?.delete()
                                playbackFile = file
                                val p = MediaPlayer()
                                p.setAudioStreamType(AudioManager.STREAM_MUSIC)
                                p.setDataSource(file.absolutePath)
                                p.setOnPreparedListener { it.start(); status = if(hindi) "${clip.sender} की क्लिप चल रही है। आवाज़ न सुनाई दे तो मीडिया वॉल्यूम बढ़ाएँ।" else "Playing ${clip.sender}'s clip. Check media volume if inaudible." }
                                p.setOnCompletionListener { it.release(); if (player === it) player = null }
                                p.setOnErrorListener { mp, _, _ -> mp.release(); if (player === mp) player = null; status = if(hindi) "आवाज़ चलाने में समस्या।" else "Audio playback error."; true }
                                player = p
                                p.prepareAsync()
                            } catch (e: Exception) { status = (if(hindi) "चल नहीं सकी: " else "Unable to play: ")+e.message }
                            finally { busy = false }
                        }
                    }, enabled = !busy) { Text(if(hindi) "चलाएँ" else "Play") }
                    OutlinedButton(onClick = {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    EventApi.request(baseUrl, "/api/voice/delete", JSONObject().put("id", clip.id), bearer)
                                }
                                status = if(hindi) "आवाज़ क्लिप हटा दी गई।" else "Voice clip removed."
                            } catch (e: Exception) { status = (if(hindi) "हटाने में समस्या: " else "Delete failed: ")+e.message }
                            finally { busy = false }
                            refresh()
                        }
                    }, enabled = !busy) { Text(if(hindi) "हटाएँ" else "Delete") }
                }
            }
        }
    }
}
