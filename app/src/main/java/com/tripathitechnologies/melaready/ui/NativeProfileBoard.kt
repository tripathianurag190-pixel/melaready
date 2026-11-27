package com.tripathitechnologies.melaready.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Voluntary event-profile photo and phone visibility. JPEG stays in the private event backend. */
@Composable
internal fun NativeProfileBoard(eventId: String, server: String, bearer: String, hindi: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phone by remember(eventId) { mutableStateOf("") }
    var visible by remember(eventId) { mutableStateOf(false) }
    var busy by remember(eventId) { mutableStateOf(false) }
    var message by remember(eventId) { mutableStateOf("") }
    var photoPreview by remember(eventId) { mutableStateOf<Bitmap?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !busy) {
            busy = true
            message = if(hindi) "JPEG फ़ोटो तैयार हो रही है…" else "Preparing JPEG…"
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        val sample = (maxOf(options.outWidth, options.outHeight) / 450).coerceAtLeast(1)
                        options.inJustDecodeBounds = false
                        options.inSampleSize = sample
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                            ?: throw IOException("Cannot open selected image")
                        val scaled = if (maxOf(bitmap.width, bitmap.height) > 400) {
                            val ratio = 400.0 / maxOf(bitmap.width, bitmap.height)
                            Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1),
                                (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
                        } else bitmap
                        val output = ByteArrayOutputStream()
                        for (quality in listOf(80, 65, 45, 30)) {
                            output.reset()
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                            if (output.size() <= 75_000) break
                        }
                        output.toByteArray().also { if (it.size > 75_000) throw IOException("Image is too large") }
                    }
                    withContext(Dispatchers.IO) {
                        EventApi.request(server, "/api/profile/photo", JSONObject().put("jpeg", Base64.encodeToString(bytes, Base64.NO_WRAP)), bearer)
                    }
                    photoPreview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    message = if(hindi) "प्रोफ़ाइल फ़ोटो केवल कार्यक्रम सदस्यों के लिए अपलोड हुई।" else "Profile photo uploaded for event members only."
                } catch (e: Exception) { message = (if(hindi) "फ़ोटो अपलोड नहीं हुई: " else "Photo upload failed: ")+e.message }
                finally { busy = false }
            }
        }
    }
    LaunchedEffect(eventId, server, bearer) {
        try {
            val snapshot = withContext(Dispatchers.IO) { EventApi.request(server, "/api/snapshot?event=$eventId", bearer = bearer) }
            val data = snapshot.optJSONObject("profile")
            phone = data?.optString("phone") ?: ""
            visible = data?.optBoolean("contact_visible") ?: false
        } catch (e: Exception) { message = (if(hindi) "प्रोफ़ाइल नहीं खुल सकी: " else "Cannot load profile: ")+e.message }
    }
    HorizontalDivider()
    Text(if (hindi) "मेरी प्रोफ़ाइल और गोपनीयता" else "My profile and privacy", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    Text(if (hindi) "फ़ोन नंबर तभी दूसरों को दिखता है जब आप अनुमति दें।" else "Your phone number is visible to joined members only with your permission.")
    OutlinedTextField(phone, { phone = it.take(15) }, modifier = Modifier.fillMaxWidth(), label = { Text(if(hindi) "वैकल्पिक फ़ोन" else "Optional phone number") })
    Row(Modifier.fillMaxWidth()) {
        Checkbox(checked = visible, onCheckedChange = { visible = it })
        Text(if (hindi) "सदस्य मेरा फ़ोन देख सकते हैं" else "Show my phone to joined members", modifier = Modifier.padding(top=12.dp))
    }
    Button(onClick = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        EventApi.request(server, "/api/profile", JSONObject().put("event", eventId).put("phone", phone).put("contact_visible", visible), bearer)
                    }
                    message = if(hindi) "गोपनीयता सेटिंग क्लाउड पर सेव हुई।" else "Privacy preferences saved to the backend."
                } catch (e:Exception) { message = (if(hindi) "सेव नहीं हुआ: " else "Saving failed: ")+e.message }
                finally {busy=false}
            }
        }
    }, enabled=!busy, modifier = Modifier.fillMaxWidth()) { Text(if (hindi) "प्रोफ़ाइल सेव करें" else "Save profile privacy") }
    photoPreview?.let { image -> Image(bitmap=image.asImageBitmap(),contentDescription=if(hindi) "चुनी प्रोफ़ाइल तस्वीर" else "Selected profile picture",modifier=Modifier.size(96.dp)) }
    OutlinedButton(onClick = { photoPicker.launch("image/*") }, enabled=!busy, modifier=Modifier.fillMaxWidth()) {
        Text(if (hindi) "प्रोफ़ाइल फोटो चुनें और अपलोड करें" else "Choose and upload profile photo")
    }
    Text(if (hindi) "फ़ोटो JPEG में बदली जाएगी, अधिकतम 75 KB।" else "The photo is converted to JPEG, maximum 75 KB; only event members can retrieve it.")
    if (message.isNotBlank()) Text(message, color=MaterialTheme.colorScheme.onSurfaceVariant)
}
