package com.tripathitechnologies.melaready.ui

import android.content.Intent
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.delay
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripathitechnologies.melaready.domain.GeoFix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Explicit, event-scoped controls. No background location, audio or device surveillance. */
private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

private fun formatTime(seconds: Long, hindi: Boolean = false): String =
    if (seconds <= 0) (if (hindi) "समय उपलब्ध नहीं" else "Time unavailable") else SimpleDateFormat("dd MMM yyyy, hh:mm a", if(hindi) Locale("hi", "IN") else Locale.ENGLISH).format(Date(seconds * 1000))

@Composable
internal fun EventCommandBoard(
    eventId: String, server: String, token: String, fix: GeoFix?, locating: Boolean,
    requestLocation: () -> Unit, hindi: Boolean,
    initialSection: String = "overview",
    onOpenVoice: () -> Unit = {},
    onOpenProfile: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val sosManager = remember(context) { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    var notificationsEnabled by remember { mutableStateOf(false) }
    val permissionPrompt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsEnabled = granted
    }
    var unseenOpenAlerts by remember { mutableIntStateOf(0) }
    var publicHelpPending by remember(eventId) { mutableIntStateOf(0) }
    var lastPublicHelpCount by remember(eventId) { mutableStateOf<Int?>(null) }
    var lastSeenSosIds by remember(eventId) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(eventId, token) {
        // Only while the event dashboard is open: NOT background push delivery.
        while (true) {
            try {
                val data = withContext(Dispatchers.IO) {
                    EventApi.request(server, "/api/snapshot?event=${Uri.encode(eventId)}", bearer=token)
                }
                val open = data.optJSONArray("sos").objects().filter { it.optString("status") == "OPEN" }
                val ids = open.map { it.optString("id") }.toSet()
                unseenOpenAlerts = ids.size
                val previous = lastSeenSosIds
                if (previous != null && ids.any { it !in previous } && notificationsEnabled) {
                    val channelId = "melaready_event_sos_v08"
                    sosManager.createNotificationChannel(NotificationChannel(channelId, "MelaReady event SOS", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "In-app team coordination notifications; not an emergency dispatch service"
                        lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                    })
                    val openApp = Intent(context, com.tripathitechnologies.melaready.MainActivity::class.java)
                    val pending = PendingIntent.getActivity(context, 9, openApp, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val notification = NotificationCompat.Builder(context,channelId)
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle(if(hindi) "नया टीम SOS" else "New team SOS")
                        .setContentText(if(hindi) "कार्यक्रम में नया SOS है। ऐप खोलें।" else "New SOS in your event. Open MelaReady.")
                        .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
                    if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) {
                        sosManager.notify(1008, notification)
                    }
                }
                val count = data.optInt("help_pending")
                publicHelpPending = count
                val priorHelp = lastPublicHelpCount
                if (priorHelp != null && count > priorHelp && notificationsEnabled) {
                    val channelId = "melaready_public_help_v09"
                    sosManager.createNotificationChannel(NotificationChannel(channelId, if(hindi) "जन सहायता" else "Public help requests", NotificationManager.IMPORTANCE_HIGH).apply {
                        enableVibration(true)
                        lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                    })
                    val pending = PendingIntent.getActivity(context, 10, Intent(context, com.tripathitechnologies.melaready.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val alert = NotificationCompat.Builder(context,channelId).setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle(if(hindi) "नया सहायता अनुरोध" else "New public help request")
                        .setContentText(if(hindi) "सहायता केंद्र खोलें।" else "Open your event help desk.")
                        .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
                    if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED) sosManager.notify(1009,alert)
                }
                lastPublicHelpCount = count
                lastSeenSosIds = ids
            } catch (_: Exception) { /* no alerts if network unavailable */ }
            delay(15000)
        }
    }
    var snapshot by remember(eventId) { mutableStateOf(JSONObject()) }
    var history by remember(eventId) { mutableStateOf(emptyList<JSONObject>()) }
    var memberInfo by remember(eventId) { mutableStateOf<JSONObject?>(null) }
    var selectedMember by remember(eventId) { mutableStateOf("") }
    var busy by remember(eventId) { mutableStateOf(false) }
    var status by remember(eventId) { mutableStateOf(if(hindi) "कार्यक्रम का डेटा क्लाउड सर्वर से आता है।" else "Event data is loaded from your cloud server.") }
    var sosText by remember(eventId) { mutableStateOf("") }
    var sosZone by remember(eventId) { mutableStateOf("") }
    var checkText by remember(eventId) { mutableStateOf("") }
    var drillText by remember(eventId) { mutableStateOf("") }
    var drillZone by remember(eventId) { mutableStateOf("") }
    var editName by remember(eventId) { mutableStateOf("") }
    var editVenue by remember(eventId) { mutableStateOf("") }
    var editInitialized by remember(eventId) { mutableStateOf(false) }
    var taskText by remember(eventId) { mutableStateOf("") }
    var reportText by remember(eventId) { mutableStateOf("") }
    var reportZone by remember(eventId) { mutableStateOf("") }
    var roleDraft by remember(eventId) { mutableStateOf("") }
    var zoneDraft by remember(eventId) { mutableStateOf("") }
    var section by rememberSaveable(eventId, initialSection) { mutableStateOf(initialSection) }
    fun language(en: String, hi: String) = if (hindi) hi else en

    suspend fun fetch() {
        val data = withContext(Dispatchers.IO) {
            EventApi.request(server, "/api/snapshot?event=${Uri.encode(eventId)}", bearer = token)
        }
        snapshot = data
        if (!editInitialized) {
            editName = data.optJSONObject("event")?.optString("name") ?: ""
            editVenue = data.optJSONObject("event")?.optString("venue") ?: ""
            editInitialized = true
        }
        if (selectedMember.isEmpty()) selectedMember = data.optJSONArray("members").objects().firstOrNull()?.optString("id") ?: ""
    }
    fun actionLabel(en:String):String = if(!hindi) en else when(en) {
        "Refresh event" -> "कार्यक्रम अपडेट करें"
        "Assign member" -> "जिम्मेदारी सौंपें"
        "Send in-app SOS" -> "टीम को SOS भेजें"
        "Acknowledge SOS" -> "SOS स्वीकार करें"
        "Resolve SOS" -> "SOS समाधान करें"
        "Cancel SOS" -> "SOS रद्द करें"
        "Add checklist" -> "तैयारी सूची में जोड़ें"
        "Update checklist" -> "तैयारी सूची अपडेट करें"
        "Save drill" -> "अभ्यास नोट सेव करें"
        "Assign task" -> "कार्य सौंपें"
        "Advance task" -> "कार्य की स्थिति बदलें"
        "Save report" -> "रिपोर्ट सेव करें"
        "Advance report" -> "रिपोर्ट की स्थिति बदलें"
        "Share 5-minute location" -> "पाँच मिनट लोकेशन साझा करें"
        "Remove location" -> "लोकेशन हटाएँ"
        "Edit event" -> "कार्यक्रम में बदलाव करें"
        "Change joining" -> "सदस्यों की अनुमति बदलें"
        "Change event archive" -> "कार्यक्रम की स्थिति बदलें"
        else -> "अपडेट कर रहे हैं"
    }
    fun execute(label: String, path: String? = null, payload: JSONObject? = null, after: (JSONObject) -> Unit = {}) {
        if (busy) return
        busy = true; status = "${actionLabel(label)}…"
        scope.launch {
            try {
                val response = if (path != null) withContext(Dispatchers.IO) { EventApi.request(server, path, payload, token) } else JSONObject()
                after(response)
                fetch()
                status = (if(hindi) "सेव हो गया · " else "Saved successfully at ")+SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            } catch (e: Exception) { status = (if(hindi) "अनुरोध विफल: " else "Request failed: ")+(e.message ?: "") }
            finally { busy = false }
        }
    }
    fun post(label: String, path: String, block: JSONObject.() -> Unit = {}) {
        val payload = JSONObject().put("event", eventId).apply(block)
        execute(label, path, payload)
    }
    LaunchedEffect(eventId, server, token) {
        try { fetch() } catch (e: Exception) { status = (if(hindi) "कार्यक्रम नहीं खुल सका: " else "Unable to load event: ")+e.message }
    }
    val event = snapshot.optJSONObject("event") ?: JSONObject()
    val owner = snapshot.optBoolean("owner")
    val archived = event.optInt("archived", 0) != 0
    val members = snapshot.optJSONArray("members").objects()
    val tasks = snapshot.optJSONArray("tasks").objects()
    val reports = snapshot.optJSONArray("reports").objects()
    val alerts = snapshot.optJSONArray("sos").objects()
    val checklist = snapshot.optJSONArray("checklist").objects()
    val drills = snapshot.optJSONArray("drills").objects()
    val locations = snapshot.optJSONArray("locations").objects()
    val me = snapshot.optString("me")
    fun localStatus(code: String): String = if (!hindi) code else when(code) {
        "OPEN" -> "खुला"; "ASSIGNED" -> "सौंपा गया"; "ACKNOWLEDGED" -> "स्वीकार हुआ"
        "RESOLVED" -> "समाधान हुआ"; "DONE" -> "पूरा"; "CANCELLED" -> "रद्द"; "SAVED" -> "सेव हुआ"
        else -> code
    }
    fun localAction(code: String): String = if (!hindi) code else when (code) {
        "event.created" -> "कार्यक्रम बना"; "event.updated" -> "कार्यक्रम बदला";
        "event.archived" -> "कार्यक्रम संग्रहित"; "event.reopened" -> "कार्यक्रम फिर खुला";
        "event.join_locked" -> "सदस्य जुड़ना बंद"; "event.join_unlocked" -> "सदस्य जुड़ना शुरू";
        "member.joined" -> "सदस्य जुड़ा"; "member.assigned" -> "जिम्मेदारी सौंपी";
        "task.created" -> "कार्य सौंपा"; "report.saved" -> "रिपोर्ट सेव हुई";
        "checklist.added" -> "तैयारी सूची में जोड़ा"; "checklist.completed" -> "तैयारी पूरी";
        "checklist.reopened" -> "तैयारी फिर खुली"; "drill.created" -> "अभ्यास दर्ज";
        "voice.sent" -> "आवाज़ संदेश भेजा"; "voice.deleted" -> "आवाज़ संदेश हटाया";
        "sos.raised" -> "SOS भेजा"; "sos.acknowledged" -> "SOS स्वीकार हुआ";
        "sos.resolved" -> "SOS समाधान हुआ"; "sos.cancelled" -> "SOS रद्द";
        "location.shared" -> "लोकेशन साझा हुई"; "location.removed" -> "लोकेशन हटाई";
        "profile.updated" -> "प्रोफ़ाइल बदली"; else -> code
    }
    fun nameOf(id: String): String = members.firstOrNull { it.optString("id") == id }?.optString("name") ?: language("Member", "सदस्य")


    val openAlerts = alerts.count { it.optString("status") in listOf("OPEN", "ACKNOWLEDGED") }
    val openTasks = tasks.count { it.optString("status") != "DONE" }
    val incompleteChecklist = checklist.count { it.optInt("completed") == 0 }
    val menu = listOf("overview","team","tasks","reports","preparation","sos","location","history") + if (owner) listOf("settings") else emptyList()
    fun sectionLabel(code: String): String = when(code) {
        "overview" -> language("Overview", "सारांश")
        "team" -> language("Team", "सदस्य")
        "tasks" -> language("Tasks", "कार्य")
        "reports" -> language("Reports", "रिपोर्ट")
        "preparation" -> language("Prepare", "तैयारी")
        "sos" -> language("SOS alerts", "SOS सूचना")
        "location" -> language("Location", "लोकेशन")
        "history" -> language("History", "इतिहास")
        "settings" -> language("Settings", "सेटिंग")
        else -> code
    }

    // One clear event identity at the top; the full cloud workspace is split into focused pages.
    Surface(color=Color(0xFF173F36), shape=RoundedCornerShape(22.dp), modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(17.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text(language("● CONNECTED EVENT", "● जुड़ा कार्यक्रम"), color=Color(0xFFC4EBD6),fontWeight=FontWeight.Bold,fontSize=11.sp, modifier=Modifier.weight(1f))
                Text(if(owner)language("CREATOR", "आयोजक") else language("MEMBER", "सदस्य"),color=Color(0xFFF8D18E),fontWeight=FontWeight.Bold,fontSize=11.sp)
            }
            Text(event.optString("name").ifEmpty{language("Loading event…", "कार्यक्रम लोड हो रहा है…")},fontSize=24.sp,color=Color.White,fontWeight=FontWeight.Black)
            Text(event.optString("venue"),color=Color(0xFFE3EFE6),fontSize=13.sp)
            Text("${language("Created", "बनाया गया")}: ${formatTime(event.optLong("created"), hindi)}",color=Color(0xFFCAE2D2),fontSize=11.sp)
            if(archived) Text(language("ARCHIVED — READ ONLY", "बंद — केवल देख सकते हैं"),color=Color(0xFFFFD6A3),fontWeight=FontWeight.Bold,fontSize=12.sp)
        }
    }
    if (openAlerts > 0) {
        Surface(color=Color(0xFFFFE5DD),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()) {
            Row(Modifier.padding(13.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Text("⚠ ${language("Active SOS alerts", "सक्रिय SOS सूचना")}: $openAlerts",modifier=Modifier.weight(1f),color=Color(0xFF9B3027),fontWeight=FontWeight.Bold)
                TextButton(onClick={section="sos"}){Text(language("View", "देखें"),color=Color(0xFF9B3027))}
            }
        }
    }
    if (publicHelpPending > 0) {
        Surface(color=Color(0xFFFFE5DD),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(language("Pending public help", "बाकी जन सहायता")+": $publicHelpPending",fontWeight=FontWeight.Bold,color=Color(0xFF9B3027))
                TextButton(onClick={context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(server+"/help-desk?event="+Uri.encode(eventId)+(if(hindi) "&lang=hi" else ""))))}){Text(language("Open help desk", "सहायता केंद्र खोलें"))}
            }
        }
    }
    if(status.isNotBlank()) Text(status,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        menu.forEach { code ->
            FilterChip(selected=section==code,onClick={section=code},label={Text(sectionLabel(code),fontSize=12.sp)},
                colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFF1B5C48),selectedLabelColor=Color.White))
        }
    }

    if (section=="overview") {
        OutlinedButton(onClick={
            if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) permissionPrompt.launch(Manifest.permission.POST_NOTIFICATIONS)
            else notificationsEnabled=!notificationsEnabled
        },modifier=Modifier.fillMaxWidth()) {Text(if(notificationsEnabled) language("Disable event alerts", "कार्यक्रम सूचना बंद करें") else language("Enable event alerts", "कार्यक्रम सूचना चालू करें"))}
        Text(language("While this event screen is open only. Sound follows phone settings.", "केवल कार्यक्रम स्क्रीन खुली होने पर। आवाज़ फ़ोन की सेटिंग के अनुसार।"),fontSize=11.sp)

        Text(language("At a glance", "एक नज़र में"),fontSize=22.sp,fontWeight=FontWeight.Black)
        Text(language("Everything for this event, grouped by purpose.","इस कार्यक्रम के सभी कार्य सही क्रम में।"),fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            BoardMetric(members.size.toString(),language("Members", "सदस्य"),Modifier.weight(1f))
            BoardMetric(openTasks.toString(),language("Open tasks", "बाकी कार्य"),Modifier.weight(1f))
            BoardMetric(openAlerts.toString(),language("SOS alerts", "SOS सूचना"),Modifier.weight(1f),important=openAlerts>0)
        }
        BoardPanel(language("Quick actions", "ज़रूरी कार्य"),language("Choose one area instead of scrolling through every form.","सभी फॉर्म में खोजने के बजाय अपना काम चुनें।")) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                BoardShortcut("⚠",language("SOS & alerts", "SOS और सूचना"),language("Event safety", "सुरक्षा"),Modifier.weight(1f),emergency=true){section="sos"}
                BoardShortcut("☷",language("Tasks", "कार्य"),"$openTasks ${language("pending", "बाकी")}",Modifier.weight(1f)){section="tasks"}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                BoardShortcut("♙",language("Team", "टीम"),"${members.size} ${language("members", "सदस्य")}",Modifier.weight(1f)){section="team"}
                BoardShortcut("▤",language("Reports", "रिपोर्ट"),"${reports.size} ${language("records", "रिकॉर्ड")}",Modifier.weight(1f)){section="reports"}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                BoardShortcut("✓",language("Preparation", "तैयारी"),"$incompleteChecklist ${language("remaining", "बाकी")}",Modifier.weight(1f)){section="preparation"}
                BoardShortcut("♫",language("Voice clips", "आवाज़ संदेश"),language("Listen & send", "सुनें और भेजें"),Modifier.weight(1f)){onOpenVoice()}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                BoardShortcut("◎",language("Team locations", "टीम लोकेशन"),language("Opt-in only", "केवल अनुमति से"),Modifier.weight(1f)){section="location"}
                BoardShortcut("◷",language("Activity history", "गतिविधि इतिहास"),language("Dated records", "दिनांक सहित"),Modifier.weight(1f)){section="history"}
            }
        }
        BoardPanel(language("Latest work", "नए अपडेट")) {
            if(tasks.isEmpty() && reports.isEmpty() && drills.isEmpty()) Text(language("No event work recorded yet.","अभी कोई कार्यक्रम कार्य दर्ज नहीं है।"),fontSize=13.sp)
            tasks.takeLast(2).asReversed().forEach { item ->
                BoardRecord(localStatus(item.optString("status")),item.optString("title"),nameOf(item.optString("assignee")),formatTime(item.optLong("created"),hindi))
            }
            reports.takeLast(2).asReversed().forEach { item ->
                BoardRecord(language("Report", "रिपोर्ट"),item.optString("details"),item.optString("zone"),formatTime(item.optLong("created"),hindi))
            }
            if(owner) OutlinedButton(onClick={section="settings"},modifier=Modifier.fillMaxWidth()) {Text(language("Creator event settings", "आयोजक की सेटिंग"))}
        }
        OutlinedButton(onClick={execute("Refresh event")},enabled=!busy,modifier=Modifier.fillMaxWidth()) {
            Text(language("Refresh event data", "कार्यक्रम अपडेट करें"))
        }
    }

    if (section=="team") {
        BoardPanel(language("Team & members", "टीम और सदस्य"),language("Select a member to assign work or inspect their event actions.","कार्य सौंपने या कार्यक्रम गतिविधि देखने के लिए सदस्य चुनें।")) {
    members.forEach { m ->
        OutlinedButton(onClick = { selectedMember = m.optString("id"); memberInfo = null }, modifier = Modifier.fillMaxWidth()) {
            Text("${m.optString("name")} · ${m.optString("role")} · ${m.optString("zone")}" +
                 if (selectedMember == m.optString("id")) " ✓" else "")
        }
    }
    Text(language("Joined members appear here. A creator can view event activity for the selected member, not private device activity.",
        "जुड़े सदस्य यहाँ दिखते हैं। आयोजक केवल आयोजन की गतिविधियाँ देख सकते हैं, फ़ोन की निजी गतिविधि नहीं."), fontSize = 12.sp)


            if(owner && !archived) {
                HorizontalDivider()
                Text(language("Assign role & zone", "भूमिका और क्षेत्र सौंपें"),fontWeight=FontWeight.Bold)
                OutlinedTextField(roleDraft,{roleDraft=it.take(60)},label={Text(language("Member role", "सदस्य की भूमिका"))},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(zoneDraft,{zoneDraft=it.take(60)},label={Text(language("Assigned zone", "सौंपा गया क्षेत्र"))},modifier=Modifier.fillMaxWidth())
                Button(onClick={
                    if(selectedMember.isBlank()||roleDraft.trim().length<2||zoneDraft.isBlank())
                        status=language("Choose a member, role and zone first.","पहले सदस्य, भूमिका और क्षेत्र चुनें।")
                    else post("Assign member", "/api/member/assign") {put("user",selectedMember);put("role",roleDraft.trim());put("zone",zoneDraft.trim())}
                },enabled=!busy,modifier=Modifier.fillMaxWidth()) {Text(language("Save member assignment", "सदस्य की जिम्मेदारी सेव करें"))}
            }
        }
        if(owner) BoardPanel(language("Selected member activity", "चुने सदस्य की गतिविधि"),language("Only event submissions, never private device activity.","सिर्फ कार्यक्रम की गतिविधि, निजी फ़ोन गतिविधि नहीं।")) {
        Text(language("Shows tasks, voluntary voice clips, reports and actions submitted inside this event only.",
            "केवल इस आयोजन में जमा किए कार्य, स्वेच्छा से भेजे वॉइस संदेश, रिपोर्ट और गतिविधियाँ दिखती हैं."), fontSize = 12.sp)
        OutlinedButton(onClick = {
            if (selectedMember.isNotEmpty()) {
                busy=true;status=language("Loading member activity…", "सदस्य की गतिविधि लोड हो रही है…")
                scope.launch {
                    try { memberInfo=withContext(Dispatchers.IO) { EventApi.request(server,"/api/member/overview?event=${Uri.encode(eventId)}&user=${Uri.encode(selectedMember)}",bearer=token) };status=language("Member activity loaded.", "सदस्य की गतिविधि लोड हो गई।") }
                    catch(e:Exception){status=(if(hindi) "सदस्य विवरण उपलब्ध नहीं: " else "Member details unavailable: ")+e.message}
                    finally{busy=false}
                }
            }
        }, enabled = !busy && selectedMember.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { Text(language("Inspect selected member", "चुने सदस्य को देखें")) }
        memberInfo?.let { info ->
            val person=info.optJSONObject("member") ?: JSONObject()
            Text("${person.optString("name")} · ${person.optString("role")}", fontWeight=FontWeight.Bold)
            Text("${info.optJSONArray("tasks").objects().size} ${language("tasks", "कार्य")} · ${info.optJSONArray("reports").objects().size} ${language("reports", "रिपोर्ट")} · ${info.optJSONArray("voice_clips").objects().size} ${language("voice clips", "आवाज़ संदेश")}")
            info.optJSONArray("voice_clips").objects().forEach { voice -> Text("${language("Voice clip", "आवाज़ संदेश")} ${voice.optInt("duration")}${language("s", "सेकंड")} · ${formatTime(voice.optLong("created"), hindi)}") }
            info.optJSONArray("activity").objects().forEach { action -> Text("${localAction(action.optString("action"))} · ${formatTime(action.optLong("created"), hindi)}") }
        }

        }
    }
    if (section=="sos") {
        BoardPanel(language("SOS · Team coordination", "SOS · टीम समन्वय"),language("In-app team alert, not emergency-service dispatch.","टीम को ऐप में सूचना, आपात सेवा को कॉल नहीं।"),emergency=true) {
    if (unseenOpenAlerts > 0) {
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(14.dp), modifier=Modifier.fillMaxWidth()) {
            Text("⚠ " + (if(hindi) "${unseenOpenAlerts} टीम SOS अभी खुले हैं" else "${unseenOpenAlerts} open team SOS alert(s)"),
                modifier=Modifier.padding(14.dp),color=MaterialTheme.colorScheme.onErrorContainer,fontWeight=FontWeight.Bold)
        }
    }
    OutlinedButton(onClick = {
        if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            permissionPrompt.launch(Manifest.permission.POST_NOTIFICATIONS)
        else notificationsEnabled = !notificationsEnabled
    },modifier=Modifier.fillMaxWidth()) {
        Text(if(notificationsEnabled) language("Disable alerts while this screen is open", "यह स्क्रीन खुली हो तो अलर्ट बंद करें")
            else language("Enable SOS and public-help notifications while viewing event", "कार्यक्रम देखते समय SOS और जन सहायता सूचना चालू करें"))
    }
    Text(language("Notifications only work while this screen is open. For true background push, the server must later add FCM. Sound follows device settings.",
        "सूचनाएँ केवल इस स्क्रीन के खुले रहने पर आती हैं। बैकग्राउंड सूचना के लिए आगे FCM चाहिए। आवाज़ फ़ोन की सेटिंग के अनुसार होगी।"),fontSize=11.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)

    Text(language("This does not call 112 or send an ambulance. If someone is in immediate danger, contact local emergency services directly.",
        "यह 112 या एम्बुलेंस को कॉल नहीं करता। तुरंत खतरे में आधिकारिक सहायता से सीधे संपर्क करें."), color = MaterialTheme.colorScheme.error)
    OutlinedTextField(sosText, { sosText = it.take(240) }, label = { Text(language("What help is needed?", "क्या सहायता चाहिए?")) }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(sosZone, { sosZone = it.take(100) }, label = { Text(language("Zone / landmark", "क्षेत्र / पहचान")) }, modifier = Modifier.fillMaxWidth())
    Button(onClick = {
        if (sosText.trim().length < 5 || sosZone.isBlank()) { status = language("Enter a description and zone first.", "पहले विवरण और क्षेत्र लिखें।") }
        else post("Send in-app SOS", "/api/sos/send") {
            put("summary", sosText.trim());put("zone", sosZone.trim())
        }
    }, enabled = !busy && !archived, modifier = Modifier.fillMaxWidth()) {
        Text(language("Send SOS to event members", "टीम को एसओएस भेजें"))
    }
    if(alerts.isEmpty()) Text(language("No team SOS alerts recorded.","अभी कोई टीम SOS सूचना दर्ज नहीं है।"),fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    alerts.forEach { a ->
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${localStatus(a.optString("status"))} · ${a.optString("summary")}", fontWeight = FontWeight.Bold)
                Text("${nameOf(a.optString("reporter"))} · ${a.optString("zone")} · ${formatTime(a.optLong("created"), hindi)}")
                if (!archived && a.optString("status") !in listOf("RESOLVED", "CANCELLED")) {
                    if (owner && a.optString("status") == "OPEN") OutlinedButton(onClick = {
                        post("Acknowledge SOS", "/api/sos/status") { put("id", a.optString("id"));put("status", "ACKNOWLEDGED") }
                    }, enabled = !busy) { Text(language("Acknowledge", "सूचना मिली")) }
                    if (owner && a.optString("status") == "ACKNOWLEDGED") OutlinedButton(onClick = {
                        post("Resolve SOS", "/api/sos/status") { put("id", a.optString("id"));put("status", "RESOLVED") }
                    }, enabled = !busy) { Text(language("Mark resolved", "समाधान हुआ")) }
                    if (owner || a.optString("reporter") == me) OutlinedButton(onClick = {
                        post("Cancel SOS", "/api/sos/status") { put("id", a.optString("id"));put("status", "CANCELLED") }
                    }, enabled = !busy) { Text(language("Cancel alert", "सूचना रद्द करें")) }
                }
            }
        }
    }


        }
    }
    if (section=="preparation") {
        BoardPanel(language("Shared preparation", "साझा तैयारी"),language("Creator-managed checklist with dated updates.","आयोजक की तैयारी सूची और समय सहित अपडेट।")) {
    if (owner && !archived) {
        OutlinedTextField(checkText, { checkText = it.take(160) }, label = { Text(language("New checklist item", "नई तैयारी का कार्य")) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { if (checkText.trim().length >= 3) post("Add checklist", "/api/checklist/add") { put("label", checkText.trim()) } else status=language("Enter at least three characters for the checklist item.","तैयारी सूची का विवरण कम से कम तीन अक्षर लिखें।") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Add checklist item", "सूची में जोड़ें")) }
    }
    if(checklist.isEmpty()) Text(language("No preparation checklist yet.","अभी कोई तैयारी सूची नहीं है।"),fontSize=13.sp)
    checklist.forEach { item ->
        Text("${if (item.optInt("completed") == 1) "✓" else "○"} ${item.optString("label")} · ${formatTime(item.optLong("updated"), hindi)}")
        if (owner && !archived) OutlinedButton(onClick = { post("Update checklist", "/api/checklist/toggle") { put("id", item.optString("id")) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Change completion", "पूरा होने की स्थिति बदलें")) }
    }

        }
        BoardPanel(language("Practice & drill log", "अभ्यास लॉग"),language("Saved records are visible to joined event members.","सेव किए गए रिकॉर्ड आयोजन के सदस्यों को दिखेंगे।")) {
    if (owner && !archived) {
        OutlinedTextField(drillText, { drillText = it.take(240) }, label = { Text(language("Drill note", "अभ्यास नोट")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(drillZone, { drillZone = it.take(100) }, label = { Text(language("Practice zone", "अभ्यास क्षेत्र")) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (drillText.trim().length >= 5 && drillZone.isNotBlank()) post("Save drill", "/api/drill/create") { put("description",drillText.trim());put("zone",drillZone.trim()) } else status=language("Enter a drill note and practice zone.","अभ्यास नोट और क्षेत्र दोनों लिखें।") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Save dated drill note", "अभ्यास सेव करें")) }
    }
    if(drills.isEmpty()) Text(language("No dated drill records yet.","अभी कोई दिनांक सहित अभ्यास रिकॉर्ड नहीं है।"),fontSize=13.sp)
    drills.forEach { note -> Text("${note.optString("description")} · ${note.optString("zone")} · ${formatTime(note.optLong("created"), hindi)}") }


        }
    }
    if (section=="tasks") {
        BoardPanel(language("Team tasks", "टीम के कार्य"),language("Assign work and record progress.","कार्य सौंपें और प्रगति देखें।")) {
    if (owner && !archived) {
        Text(language("Assign to member", "सदस्य चुनें"),fontWeight=FontWeight.SemiBold,fontSize=13.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            members.forEach { m ->
                val id=m.optString("id")
                FilterChip(selected=selectedMember==id,onClick={selectedMember=id},label={Text(m.optString("name"),fontSize=12.sp)})
            }
        }
        OutlinedTextField(taskText, { taskText = it.take(160) }, label = { Text(language("Task description", "कार्य विवरण")) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (taskText.trim().length >= 3 && selectedMember.isNotBlank()) post("Assign task", "/api/task/create") {
            put("title", taskText.trim());put("assignee", selectedMember);put("client_id", java.util.UUID.randomUUID().toString())
        } else status=language("Choose a member and enter a task description.","सदस्य चुनें और कार्य का विवरण लिखें।") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Assign selected member", "चुने सदस्य को सौंपें")) }
    }
    if(tasks.isEmpty()) Text(language("No tasks assigned yet.","अभी कोई कार्य नहीं सौंपा गया है।"),fontSize=13.sp)
    tasks.forEach { task ->
        Text("${localStatus(task.optString("status"))} · ${task.optString("title")} · ${nameOf(task.optString("assignee"))} · ${formatTime(task.optLong("created"), hindi)}")
        if (!archived && (owner || task.optString("assignee") == me) && task.optString("status") != "DONE") OutlinedButton(onClick = {
            post("Advance task", "/api/task/advance") { put("id",task.optString("id")) }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Advance task status", "कार्य की स्थिति बढ़ाएँ")) }
    }

        }
    }
    if (section=="reports") {
        BoardPanel(language("Incident reports", "घटना रिपोर्ट"),language("Report facts, zone and follow-up status.","तथ्य, स्थान और आगे की स्थिति दर्ज करें।")) {
    if (!archived) {
        OutlinedTextField(reportText, { reportText = it.take(240) }, label = { Text(language("Incident observation (event members)", "घटना की जानकारी")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(reportZone, { reportZone = it.take(100) }, label = { Text(language("Zone", "क्षेत्र")) }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { if (reportText.trim().length >= 5 && reportZone.isNotBlank()) post("Save report", "/api/report/create") {
            put("details",reportText.trim());put("zone",reportZone.trim());put("client_id",java.util.UUID.randomUUID().toString())
        } else status=language("Enter an incident description and zone.","घटना का विवरण और क्षेत्र दोनों लिखें।") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Submit dated incident report", "दिनांक सहित रिपोर्ट भेजें")) }
    }
    if(owner && reports.isNotEmpty()) {
        Text(language("Select a member for report follow-up", "रिपोर्ट पर आगे काम करने के लिए सदस्य चुनें"),fontSize=12.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            members.forEach { m ->
                val id=m.optString("id")
                FilterChip(selected=selectedMember==id,onClick={selectedMember=id},label={Text(m.optString("name"),fontSize=12.sp)})
            }
        }
    }
    if(reports.isEmpty()) Text(language("No incident reports yet.","अभी कोई घटना रिपोर्ट नहीं है।"),fontSize=13.sp)
    reports.forEach { report ->
        Text("${localStatus(report.optString("status"))} · ${report.optString("details")} · ${formatTime(report.optLong("created"), hindi)}")
        if (owner && !archived && report.optString("status") != "RESOLVED") OutlinedButton(onClick = {
            post("Advance report", "/api/report/advance") {
                put("id",report.optString("id"))
                put("assignee", selectedMember)
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Creator: next report status", "आयोजक: रिपोर्ट आगे बढ़ाएँ")) }
    }


        }
    }
    if (section=="location") {
        BoardPanel(language("Team location sharing", "टीम लोकेशन"),language("Explicit consent · 5-minute expiry · no background tracking.","स्पष्ट अनुमति · पाँच मिनट की अवधि · बैकग्राउंड ट्रैकिंग नहीं।")) {
    Text(language("Only an explicitly shared location is sent, and it expires after five minutes. No background tracking.",
        "आपकी अनुमति से ही लोकेशन भेजी जाती है और पाँच मिनट बाद खत्म हो जाती है। बैकग्राउंड ट्रैकिंग नहीं है."))
    OutlinedButton(onClick = requestLocation, modifier = Modifier.fillMaxWidth()) { Text(language("Get fresh location on device", "नई लोकेशन लें")) }
    Button(onClick = {
        val available = fix
        val age = if (available == null) Long.MAX_VALUE else (SystemClock.elapsedRealtimeNanos() - available.elapsedNanos) / 1_000_000_000
        if (available == null || age > 120) { status = language("Get a fresh location first (within 120 seconds).", "पहले नई लोकेशन लें (120 सेकंड के भीतर)।") }
        else post("Share 5-minute location", "/api/location/share") {
            put("lat", available.latitude);put("lng", available.longitude)
            put("accuracy", (available.accuracy ?: 9999f).toDouble());put("captured",available.capturedAt/1000)
        }
    }, enabled = !busy && !archived && !locating, modifier = Modifier.fillMaxWidth()) { Text(language("Share my location for 5 minutes", "मेरी लोकेशन 5 मिनट साझा करें")) }
    OutlinedButton(onClick = { post("Remove location", "/api/location/remove") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Stop sharing my location", "लोकेशन साझा करना बंद करें")) }
    if(locations.isEmpty()) Text(language("No active opt-in location snapshots.","अभी कोई अनुमति से साझा लोकेशन नहीं है।"),fontSize=13.sp)
    locations.forEach { place ->
        val lat = place.optDouble("lat");val lng = place.optDouble("lng")
        OutlinedButton(onClick = {
            val uri=Uri.parse("https://www.openstreetmap.org/?mlat=$lat&mlon=$lng#map=16/$lat/$lng")
            try { context.startActivity(Intent(Intent.ACTION_VIEW,uri)) } catch (_: Exception) { status=language("No map application available", "नक्शे का ऐप उपलब्ध नहीं") }
        }, modifier = Modifier.fillMaxWidth()) {
            Text("${place.optString("name")} · ±${place.optInt("accuracy")} ${language("m", "मी")} · ${formatTime(place.optLong("captured"), hindi)} · ${language("Open map", "नक्शा खोलें")}")
        }
    }


        }
    }
    if (section=="settings") {
        if(owner) BoardPanel(language("Creator settings", "आयोजक की सेटिंग"),language("Only the event creator may change these settings.","सिर्फ कार्यक्रम बनाने वाला इन्हें बदल सकता है।")) {
    if (owner && snapshot.optBoolean("help_protected")) {
        Text(language("Confirm your password in the secure help desk to change event settings.", "कार्यक्रम सेटिंग बदलने के लिए सुरक्षित सहायता केंद्र में पासवर्ड जाँचें।"))
        OutlinedButton(onClick={context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(server+"/help-desk?event="+Uri.encode(eventId)+(if(hindi) "&lang=hi" else ""))))},modifier=Modifier.fillMaxWidth()){Text(language("Open protected creator controls", "सुरक्षित आयोजक नियंत्रण खोलें"))}
    } else if (owner) {
        OutlinedTextField(editName, { editName=it.take(80) }, label = { Text(language("Event name", "कार्यक्रम नाम")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(editVenue, { editVenue=it.take(120) }, label = { Text(language("Venue", "स्थान")) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { post("Edit event", "/api/event/update") { put("name",editName.trim());put("venue",editVenue.trim()) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(language("Save event details", "विवरण सेव करें")) }
        OutlinedButton(onClick = { post("Change joining", "/api/event/lock") { put("locked",event.optInt("locked") == 0) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (event.optInt("locked") == 1) language("Allow new members", "नए सदस्यों को अनुमति दें") else language("Lock event joining", "नए सदस्यों को रोकें"))
        }
        OutlinedButton(onClick = { post("Change event archive", "/api/event/archive") { put("archived", !archived) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (archived) language("Reopen event", "आयोजन फिर खोलें") else language("Archive event (read-only)", "आयोजन बंद करें"))
        }
    }

        } else Text(language("Only the event creator can change settings.","सिर्फ आयोजक सेटिंग बदल सकते हैं।"))
    }
    if (section=="history") {
        BoardPanel(language("Activity timeline", "गतिविधि इतिहास"),language("Every submitted event action includes its server date and time.","हर दर्ज कार्रवाई का दिनांक और समय सर्वर से आता है।")) {
    OutlinedButton(onClick = {
        if (!busy) {
            busy=true
            scope.launch {
                try {
                    val json=withContext(Dispatchers.IO) { EventApi.request(server,"/api/activity?event=${Uri.encode(eventId)}",bearer=token) }
                    history=json.optJSONArray("activity").objects()
                    status=language("Event timeline refreshed.","आयोजन इतिहास अपडेट हुआ।")
                } catch (e:Exception) { status=(if(hindi) "इतिहास उपलब्ध नहीं: " else "Timeline unavailable: ")+e.message }
                finally {busy=false}
            }
        }
    }, enabled = !busy, modifier=Modifier.fillMaxWidth()) { Text(language("Load event activity history", "आयोजन इतिहास देखें")) }
    history.forEach { a -> Text("${formatTime(a.optLong("created"), hindi)} · ${a.optString("actor_name")} · ${localAction(a.optString("action"))} · ${a.optString("detail")}") }
    Text(language("The activity timeline records submitted event actions, not everything someone does on their phone.",
        "इतिहास केवल आयोजन में भेजी गतिविधियाँ दिखाता है, फ़ोन की हर गतिविधि नहीं."),fontSize=12.sp)
        }
    }
    if (section!="overview") {
        Surface(color=Color(0xFFEAF0E6),shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()) {
            Text(status,fontSize=12.sp,color=Color(0xFF205E4A),modifier=Modifier.padding(12.dp))
        }
        OutlinedButton(onClick={section="overview"},modifier=Modifier.fillMaxWidth()) {Text(language("← Back to event overview", "← कार्यक्रम सारांश पर जाएँ"))}
    }

}

@Composable
private fun BoardPanel(title: String, subtitle: String = "", emergency: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),color=Color.White,
        border=androidx.compose.foundation.BorderStroke(1.dp,if(emergency) Color(0xFFF0C9C0) else Color(0xFFE3E8DF))) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
            Text(title,fontWeight=FontWeight.Black,fontSize=20.sp,color=if(emergency) Color(0xFF9B3027) else Color(0xFF173F36))
            if(subtitle.isNotEmpty()) Text(subtitle,fontSize=12.sp,color=Color(0xFF66756B))
            content()
        }
    }
}

@Composable
private fun BoardMetric(value: String, title: String, modifier: Modifier, important:Boolean=false) {
    Surface(modifier=modifier,shape=RoundedCornerShape(16.dp),color=if(important)Color(0xFFFFE5DD) else Color(0xFFEAF0E6)) {
        Column(Modifier.padding(horizontal=10.dp,vertical=13.dp)) {
            Text(value,fontSize=23.sp,fontWeight=FontWeight.Black,color=if(important)Color(0xFF9B3027) else Color(0xFF173F36))
            Text(title,fontSize=11.sp,color=Color(0xFF526A5D))
        }
    }
}

@Composable
private fun BoardShortcut(icon: String,title: String, subtitle: String, modifier: Modifier=Modifier,emergency:Boolean=false,onClick:()->Unit) {
    Surface(onClick=onClick,modifier=modifier.heightIn(min=105.dp),shape=RoundedCornerShape(17.dp),
        color=if(emergency)Color(0xFFFFEAE5) else Color(0xFFF2F5F0),
        border=androidx.compose.foundation.BorderStroke(1.dp,if(emergency)Color(0xFFF4C8C0) else Color(0xFFE3E8DF))) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(icon,fontSize=20.sp,color=if(emergency)Color(0xFFA33F32) else Color(0xFF235C49))
            Text(title,fontSize=14.sp,fontWeight=FontWeight.Bold,color=Color(0xFF173F36))
            Text(subtitle,fontSize=11.sp,color=Color(0xFF647568))
        }
    }
}

@Composable
private fun BoardRecord(tag:String, text:String, note:String, time:String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
            Surface(shape=RoundedCornerShape(7.dp),color=Color(0xFFEAF0E6)) {
                Text(tag,fontSize=10.sp,fontWeight=FontWeight.Bold,color=Color(0xFF1C5743),modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp))
            }
            Spacer(Modifier.width(9.dp))
            Text(text,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
        }
        Text("$note · $time",fontSize=11.sp,color=Color(0xFF65796E))
        HorizontalDivider(color=Color(0xFFE9EDE6))
    }
}
