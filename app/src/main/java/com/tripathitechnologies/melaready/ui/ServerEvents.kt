package com.tripathitechnologies.melaready.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripathitechnologies.melaready.AppState
import com.tripathitechnologies.melaready.domain.GeoFix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private data class ServerEvent(val id: String, val name: String, val venue: String, val code: String, val owner: Boolean = false)

/** Native event actions: no JavaScript onclick / embedded browser is required. */
internal object EventApi {
    fun request(baseUrl: String, path: String, body: JSONObject? = null, bearer: String = ""): JSONObject {
        val normalized = baseUrl.trim().trimEnd('/')
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            throw IOException("Enter a server address beginning with http:// or https://")
        }
        val connection = (URL(normalized + path).openConnection() as HttpURLConnection)
        connection.connectTimeout = 20000
        connection.readTimeout = 55000
        connection.useCaches = false
        connection.requestMethod = if (body == null) "GET" else "POST"
        connection.setRequestProperty("Accept", "application/json")
        if (bearer.isNotEmpty()) connection.setRequestProperty("Authorization", "Bearer $bearer")
        try {
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val parsed = try { JSONObject(response) } catch (_: Exception) { JSONObject() }
            if (status !in 200..299) throw IOException(parsed.optString("error").ifBlank { "Server returned HTTP $status" })
            if (response.isBlank()) throw IOException("Server returned no data")
            return parsed
        } finally {
            connection.disconnect()
        }
    }

    fun download(baseUrl: String, path: String, bearer: String): ByteArray {
        val normalized = baseUrl.trim().trimEnd('/')
        val connection = URL(normalized + path).openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 55000
        connection.setRequestProperty("Authorization", "Bearer $bearer")
        try {
            if (connection.responseCode !in 200..299) throw IOException("Audio unavailable (HTTP ${connection.responseCode})")
            val length = connection.contentLength
            if (length > 350_000) throw IOException("Clip too large")
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size > 350_000) throw IOException("Clip exceeds limit")
            return bytes
        } finally { connection.disconnect() }
    }
}

@Composable
internal fun NativeSharedEvents(model: AppState, geo: GeoFix?, locating: Boolean, requestLocation: () -> Unit, role: String = "both", openFullWorkspace: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hindi = model.workspace.hindi
    fun tr(en: String, hi: String) = if (hindi) hi else en
    val server = "https://melaready-api.onrender.com"
    var screen by rememberSaveable { mutableStateOf("entry") }
    var organisation by rememberSaveable { mutableStateOf("") }
    var joinPin by remember { mutableStateOf("") }
    var accountName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var registering by rememberSaveable { mutableStateOf(false) }
    var eventName by rememberSaveable { mutableStateOf("") }
    var venue by rememberSaveable { mutableStateOf("") }
    var invite by rememberSaveable { mutableStateOf("") }
    var selectedEventId by remember { mutableStateOf(model.selectedSharedEventId) }
    var joined by remember { mutableStateOf(emptyList<ServerEvent>()) }
    var latest by remember { mutableStateOf<ServerEvent?>(null) }
    var busy by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf<Boolean?>(null) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var workspaceTab by rememberSaveable { mutableStateOf("event") }
    val token = model.sharedToken
    val signedIn = token.isNotBlank()

    fun runAction(en: String, hi: String, action: suspend () -> String) {
        if (busy) return
        busy = true; error = false; message = tr(en, hi) + "…"
        scope.launch {
            try { message = action(); error = false }
            catch (e: Exception) { message = tr("Request failed: ", "अनुरोध असफल: ") + (e.message ?: tr("Check your connection", "कनेक्शन जाँचें")); error = true }
            finally { busy = false }
        }
    }
    suspend fun loadEvents() {
        joined = parseEvents(withContext(Dispatchers.IO) { EventApi.request(server, "/api/events", bearer = model.sharedToken) }).filter { role == "both" || (role == "authority" && it.owner) || (role == "staff" && !it.owner) }
        latest = joined.find { it.id == selectedEventId } ?: latest
    }
    fun select(event: ServerEvent) {
        latest = event; selectedEventId = event.id; model.selectedSharedEventId = event.id
        screen = "workspace"; workspaceTab = "event"
    }
    LaunchedEffect(Unit) {
        // Fixed production HTTPS domain: no per-user server URL or manual IP entry.
        model.sharedServerUrl = server
        try {
            val result = withContext(Dispatchers.IO) { EventApi.request(server, "/health") }
            connected = result.optBoolean("ok")
        } catch (_: Exception) { connected = false }
        if (model.sharedToken.isNotBlank()) {
            try { loadEvents(); if (selectedEventId.isNotBlank()) {
                latest = joined.find { it.id == selectedEventId }
                if (latest != null) screen = "workspace"
            } } catch (_: Exception) { /* signed-in session may have expired */ }
        }
    }

    // Keep all existing navigation, local practice and event API functions. Only the cloud UI is refreshed.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (screen != "entry") TextButton(onClick = { screen = "entry"; message = "" }) { Text("‹ " + tr("Back", "वापस")) }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(22.dp), color = if (connected == true) Color(0xFFE3F2E8) else Color(0xFFF1EEE7)) {
            Text(when (connected) { true -> tr("● Cloud connected", "● क्लाउड जुड़ा है"); false -> tr("● Reconnecting", "● पुनः जुड़ रहा है"); else -> tr("● Connecting", "● जुड़ रहा है") },
                color = Color(0xFF185B45), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
    if (message.isNotBlank()) Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
        Text(message, color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(12.dp), fontSize = 13.sp)
    }
    if (!signedIn) {
        Text(if(role=="authority") tr("Event Authority", "आयोजक") else if(role=="staff") tr("Team Member", "टीम सदस्य") else tr("Your connected team starts here", "आपकी जुड़ी हुई टीम यहाँ से शुरू होती है"), fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(tr("Your event is safely stored in the cloud. Sign in to create or join.", "आपका कार्यक्रम क्लाउड में सेव रहता है। बनाने या जुड़ने के लिए साइन इन करें।"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { registering = false }, modifier = Modifier.weight(1f)) { Text(tr("Sign in", "साइन इन")) }
            OutlinedButton(onClick = { registering = true }, modifier = Modifier.weight(1f)) { Text(tr("Register", "खाता बनाएँ")) }
        }
        if (registering) OutlinedTextField(accountName, {accountName=it.take(60)}, label={ Text(tr("Full name", "पूरा नाम")) }, singleLine=true, modifier=Modifier.fillMaxWidth())
        if(registering && role=="authority") OutlinedTextField(organisation,{organisation=it.take(80)},label={Text(tr("Organisation name","संस्था का नाम"))},singleLine=true,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(email, {email=it.take(120)}, label={Text(tr("Email address", "ईमेल पता"))}, singleLine=true, keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email), modifier=Modifier.fillMaxWidth())
        OutlinedTextField(password, {password=it.take(128)}, label={Text(tr("Password (8+ characters)", "पासवर्ड (कम से कम 8 अक्षर)"))}, visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(), singleLine=true, modifier=Modifier.fillMaxWidth())
        Button(onClick = { runAction("Signing in", "साइन इन कर रहे हैं") {
            if (email.trim().isEmpty() || password.length < 8) throw IOException(tr("Enter your email and password (8+ characters)", "ईमेल और 8+ अक्षर का पासवर्ड डालें"))
            if (registering && accountName.trim().length < 2) throw IOException(tr("Enter your full name", "अपना पूरा नाम डालें"))
            val endpoint = if (registering) "/api/register" else "/api/login"
            val payload = JSONObject().put("email",email.trim()).put("password",password)
            if (registering) { payload.put("name",accountName.trim()); if(role=="authority") { if(organisation.trim().length<2) throw IOException(tr("Enter organisation name","संस्था का नाम लिखें")); payload.put("organisation",organisation.trim()) } }
            val result = withContext(Dispatchers.IO) { EventApi.request(server,endpoint,payload) }
            model.sharedToken = result.getString("token"); password = ""
            loadEvents(); screen = "entry"
            tr("You're signed in. Create an event or join by private code.", "साइन इन सफल। नया कार्यक्रम बनाएँ या निजी कोड से जुड़ें।")
        } }, enabled=!busy, modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text(if (registering) tr("Create account", "खाता बनाएँ") else tr("Sign in securely", "सुरक्षित साइन इन")) }
        Text(tr("Passwords are verified by the server and are not saved in this screen.", "पासवर्ड सर्वर पर जाँचे जाते हैं और इस स्क्रीन पर सेव नहीं होते।"),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    when(screen) {
        "entry" -> {
            Text(if(role=="authority") tr("Authority command centre","आयोजक नियंत्रण केंद्र") else if(role=="staff") tr("Team workspace","टीम कार्यस्थल") else tr("Create or join an event", "कार्यक्रम बनाएँ या जुड़ें"), fontSize=28.sp, fontWeight=FontWeight.Bold)
            Text(tr("Your team, ready together. Choose what you'd like to do.", "आपकी टीम, साथ तैयार। आगे क्या करना है चुनें।"),color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp),modifier=Modifier.fillMaxWidth()) {
                if(role!="staff") CloudActionCard(tr("Create event", "कार्यक्रम बनाएँ"), tr("Start a new team", "नई टीम शुरू करें"),"+",true, Modifier.weight(1f)) {screen="create"}
                if(role!="authority") CloudActionCard(tr("Join event", "कार्यक्रम से जुड़ें"), tr("Private code only", "केवल निजी कोड"),"⌗",false,Modifier.weight(1f)) {screen="join"}
            }
            if (joined.isNotEmpty()) {
                Text(tr("Your events", "आपके कार्यक्रम"),fontSize=20.sp,fontWeight=FontWeight.Bold)
                joined.forEach { ev ->
                    OutlinedButton(onClick={select(ev)},modifier=Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth()) {
                        Text(ev.name,fontWeight=FontWeight.Bold)
                        Text("${ev.venue} · ${ev.code}",fontSize=12.sp)
                    } }
                }
            }
            OutlinedButton(onClick={runAction("Refreshing", "ताज़ा कर रहे हैं") { loadEvents(); tr("Events refreshed", "कार्यक्रम अपडेट हुए") }},modifier=Modifier.fillMaxWidth(),enabled=!busy) {Text(tr("Refresh my events", "मेरे कार्यक्रम अपडेट करें"))}
            TextButton(onClick={model.sharedToken="";model.selectedSharedEventId="";joined=emptyList();latest=null;selectedEventId=""},modifier=Modifier.fillMaxWidth()){Text(tr("Sign out", "साइन आउट"))}
        }
        "create" -> {
            Text(tr("Create your event", "अपना कार्यक्रम बनाएँ"),fontSize=27.sp,fontWeight=FontWeight.Bold)
            Text(tr("Give your team a name and meeting place. You'll receive a unique invite code.", "टीम का नाम और मिलने का स्थान डालें। आपको अलग आमंत्रण कोड मिलेगा।"))
            OutlinedTextField(eventName,{eventName=it.take(80)},label={Text(tr("Event name", "कार्यक्रम का नाम"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(venue,{venue=it.take(120)},label={Text(tr("Venue / district", "स्थान / जिला"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(onClick={runAction("Creating event", "कार्यक्रम बना रहे हैं") {
                if (eventName.trim().length < 2 || venue.trim().length < 2) throw IOException(tr("Enter event name and venue", "कार्यक्रम का नाम और स्थान लिखें"))
                val result=withContext(Dispatchers.IO) {EventApi.request(server,"/api/event/create",JSONObject().put("name",eventName.trim()).put("venue",venue.trim()),model.sharedToken)}
                val code=result.getString("invite")
                if (!Regex("[A-Z]{3}[0-9]{3}").matches(code)) throw IOException(tr("Invalid event code", "गलत कार्यक्रम कोड"))
                val ev=ServerEvent(result.getString("id"),result.optString("name",eventName),result.optString("venue",venue),code,true)
                select(ev); loadEvents()
                tr("Event created successfully! Share the invite code.", "कार्यक्रम बन गया! आमंत्रण कोड साझा करें।")
            }},enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(tr("Create shared event", "साझा कार्यक्रम बनाएँ"))}
        }
        "join" -> {
            Text(tr("Join your team", "अपनी टीम से जुड़ें"),fontSize=28.sp,fontWeight=FontWeight.Bold)
            Text(tr("Enter the private six-character staff code. Public QR opens visitor assistance only.", "निजी छह अक्षरों का टीम कोड डालें। सार्वजनिक QR केवल जन सहायता खोलता है।"))
            OutlinedTextField(invite,{ invite=it.uppercase(Locale.US).filter{c->c in 'A'..'Z'||c in '0'..'9'}.take(6) }, label={Text(tr("Invite code", "आमंत्रण कोड"))},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(joinPin,{joinPin=it.filter(Char::isDigit).take(6)},label={Text(tr("Joining PIN (if enabled)","प्रवेश PIN (यदि लागू हो)"))},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(onClick={runAction("Joining event", "कार्यक्रम में जुड़ रहे हैं") {
                if (!Regex("[A-Z]{3}[0-9]{3}").matches(invite)) throw IOException(tr("Enter 3 letters and 3 numbers", "3 अंग्रेज़ी अक्षर और 3 अंक डालें"))
                val result=withContext(Dispatchers.IO){EventApi.request(server,"/api/event/join",JSONObject().put("invite",invite).put("pin",joinPin),model.sharedToken)}
                select(ServerEvent(result.getString("id"),result.getString("name"),result.getString("venue"),result.getString("invite")))
                joinPin=""; loadEvents(); tr("Joined event successfully", "आप कार्यक्रम में जुड़ गए")
            }}, enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(tr("Join event", "कार्यक्रम से जुड़ें"))}
        }
        "workspace" -> {
            val ev=latest ?: joined.find { it.id==selectedEventId }
            if (ev==null) {
                Text(tr("Select an event first", "पहले कार्यक्रम चुनें"))
                TextButton(onClick={screen="entry"}){Text(tr("My events", "मेरे कार्यक्रम"))}
            } else {
                Surface(color=if(ev.owner) Color(0xFF173F36) else Color(0xFF254F85),shape=RoundedCornerShape(24.dp),modifier=Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Text(if(ev.owner) tr("● AUTHORITY COMMAND CENTRE", "● आयोजक नियंत्रण केंद्र") else tr("● TEAM MEMBER WORKSPACE", "● टीम सदस्य कार्यस्थल"),color=Color(0xFFBEE6D0),fontSize=12.sp,fontWeight=FontWeight.Bold)
                        Text(ev.name,color=Color.White,fontSize=25.sp,fontWeight=FontWeight.Bold)
                        Text(ev.venue,color=Color(0xFFE1E9E3))
                        Text(tr("Invite code", "आमंत्रण कोड"),color=Color(0xFFE1E9E3),fontSize=12.sp)
                        Text(ev.code,color=Color.White,fontSize=32.sp,fontWeight=FontWeight.Black,letterSpacing=4.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick={
                                val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("MelaReady invite",ev.code))
                                Toast.makeText(context,tr("Code copied", "कोड कॉपी हुआ"),Toast.LENGTH_SHORT).show()
                            },modifier=Modifier.weight(1f)){Text(tr("Copy", "कॉपी"), color = Color.White)}
                            OutlinedButton(onClick={
                                val uri=ev.code
                                val intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply {type="text/plain";putExtra(android.content.Intent.EXTRA_TEXT,uri)}
                                context.startActivity(android.content.Intent.createChooser(intent,tr("Share event", "कार्यक्रम साझा करें")))
                            },modifier=Modifier.weight(1f)){Text(tr("Share", "भेजें"), color = Color.White)}
                        }
                    }
                }
                TextButton(onClick={runAction("Refreshing", "ताज़ा कर रहे हैं") { loadEvents(); tr("Event refreshed", "कार्यक्रम अपडेट हुआ") }},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(tr("Refresh event code", "कार्यक्रम कोड अपडेट करें"))}
                OutlinedButton(onClick={
                    val link=server+"/help-desk?event="+android.net.Uri.encode(ev.id)+(if(hindi) "&lang=hi" else "")
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(link)))
                },modifier=Modifier.fillMaxWidth()){Text(if(ev.owner) tr("Authority help desk & security", "आयोजक सहायता केंद्र और सुरक्षा") else tr("My assistance assignments", "मेरे सहायता कार्य"))}
                Text(tr("Creator: confirm your password in the secure web desk to display the public QR. Members use their private code only.", "आयोजक: जन QR दिखाने के लिए सुरक्षित वेब केंद्र में पासवर्ड सत्यापित करें। सदस्य केवल निजी कोड प्रयोग करें।"),fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                // All event operations are accessible from a focused dashboard, not one long Manage form.
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    listOf("event","sos","voice","profile").forEach { tab ->
                        val en=when(tab){"event"->"Event";"sos"->"SOS";"voice"->"Voice";else->"Profile"}
                        val hi=when(tab){"event"->"कार्यक्रम";"sos"->"SOS";"voice"->"आवाज़";else->"प्रोफ़ाइल"}
                        val selected=workspaceTab==tab
                        if(selected) Button(onClick={workspaceTab=tab},modifier=Modifier.weight(1f),
                            colors=ButtonDefaults.buttonColors(containerColor=if(tab=="sos")Color(0xFFA83D2D) else Color(0xFF205E4A)),
                            contentPadding=PaddingValues(horizontal=3.dp,vertical=9.dp)) {Text(tr(en,hi),fontSize=12.sp,maxLines=1)}
                        else OutlinedButton(onClick={workspaceTab=tab},modifier=Modifier.weight(1f),
                            contentPadding=PaddingValues(horizontal=3.dp,vertical=9.dp)) {Text(tr(en,hi),fontSize=12.sp,maxLines=1)}
                    }
                }
                when(workspaceTab) {
                    "voice" -> VoiceBoard(selectedEventId,server,model.sharedToken,hindi)
                    "profile" -> NativeProfileBoard(selectedEventId,server,model.sharedToken,hindi)
                    "sos" -> EventCommandBoard(selectedEventId,server,model.sharedToken,geo,locating,requestLocation,hindi,
                        initialSection="sos",onOpenVoice={workspaceTab="voice"},onOpenProfile={workspaceTab="profile"})
                    else -> EventCommandBoard(selectedEventId,server,model.sharedToken,geo,locating,requestLocation,hindi,
                        initialSection="overview",onOpenVoice={workspaceTab="voice"},onOpenProfile={workspaceTab="profile"})
                }
            }
        }
    }
}

@Composable
private fun CloudActionCard(title: String, subtitle: String, symbol: String, highlighted: Boolean, modifier: Modifier=Modifier, onClick: () -> Unit) {
    Surface(onClick=onClick,modifier=modifier.heightIn(min=155.dp),shape=RoundedCornerShape(20.dp),color=if(highlighted) Color(0xFF1B5C48) else Color(0xFFE8EFE6),shadowElevation=2.dp) {
        Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            val color=if(highlighted) Color.White else Color(0xFF153D35)
            Text(symbol,fontSize=28.sp,color=color,fontWeight=FontWeight.Bold)
            Text(title,fontSize=18.sp,color=color,fontWeight=FontWeight.Bold)
            Text(subtitle,fontSize=12.sp,color=color)
        }
    }
}

private fun parseEvents(response: JSONObject): List<ServerEvent> {
    val array = response.optJSONArray("events") ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val e = array.optJSONObject(index) ?: return@mapNotNull null
        ServerEvent(e.optString("id"), e.optString("name"), e.optString("venue"), e.optString("invite"), e.optString("lead_id")==response.optJSONObject("user")?.optString("id"))
    }
}
