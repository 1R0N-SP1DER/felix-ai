package com.felix.faze

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import android.media.projection.MediaProjectionManager

private val TABS = listOf("general" to "General", "voice" to "Voice", "agent" to "Agent", "advanced" to "Advanced")

/**
 * The settings page of the web UI (#settings-view): a back arrow and title, four tabs (General, Voice, Agent, Advanced) and
 * glassy section cards with the same labels. Controls that already work in the app are real; the rest stay in place, dimmed and
 * marked "soon", so each later patch only has to switch its controls on.
 */
@Composable
fun SettingsScreen(core: FazeCore, onBack: () -> Unit) {
    var tab by remember { mutableStateOf("general") }
    Column(modifier = Modifier.fillMaxSize().background(Palette.Bg)) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable { onBack() }, contentAlignment = Alignment.Center) {
                Text("←", color = Palette.Dim, fontSize = 18.sp)
            }
            Text("Settings", color = Palette.Text, fontSize = 20.8.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .drawBehind { drawLine(Palette.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for ((id, label) in TABS) {
                val on = id == tab
                val brush = accentGradient()
                Text(
                    label,
                    color = if (on) Palette.Text else Palette.Muted,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable { tab = id }
                        .drawBehind {
                            if (on) drawRoundRect(brush, Offset(12.dp.toPx(), size.height - 2.dp.toPx()), Size(size.width - 24.dp.toPx(), 2.dp.toPx()), CornerRadius(2.dp.toPx()))
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp).rise(0, tab)) {
            when (tab) {
                "general" -> GeneralTab(core)
                "voice" -> VoiceTab(core)
                "agent" -> AgentTab(core)
                else -> AdvancedTab(core)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------- General

@Composable
private fun GeneralTab(core: FazeCore) {
    var accent by remember { mutableStateOf(core.settings.accent) }
    SettingsCard("Profile") {
        var name by remember { mutableStateOf(core.settings.user) }
        val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri -> if (uri != null) core.setProfilePhoto(uri) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            Avatar(core, 64.dp, 26.sp, Modifier.clickable { pick.launch("image/*") })
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Change photo", color = Palette.Accent, fontSize = 14.sp, modifier = Modifier.clickable { pick.launch("image/*") }.padding(vertical = 4.dp))
                if (ProfilePhoto.file(androidx.compose.ui.platform.LocalContext.current).isFile && core.profileRev >= 0) Text("Remove photo", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.clickable { core.clearProfilePhoto() }.padding(vertical = 4.dp))
            }
        }
        SettingRow("Name", "What Faze calls you, and the name shown in the sidebar. Just for you, it is not an account.") {}
        FieldBox(name, false, Modifier.fillMaxWidth()) { name = it; core.setUserName(it) }
    }
    SettingsCard("Look") {
        SettingRow("Accent") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (a in Accents.all) {
                    val on = a.name == accent
                    Box(
                        modifier = Modifier
                            .let { if (on) it.scale(1.12f) else it }
                            .size(28.dp)
                            .clip(CircleShape)
                            .border(2.dp, if (on) Palette.Text else Color.Transparent, CircleShape)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(a.light), Color(a.partner))))
                            .clickable { accent = a.name; core.setAccent(a) },
                    )
                }
            }
        }
        var themeMode by remember { mutableStateOf(core.settings.themeMode) }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Theme", color = Palette.Text, modifier = Modifier.padding(bottom = 8.dp))
            Seg(listOf("dark" to "Dark", "light" to "Light", "black" to "Black"), themeMode, small = true) { themeMode = it; core.setThemeMode(it) }
            Text("Black switches the pixels off on AMOLED screens.", color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Text size", color = Palette.Text, modifier = Modifier.padding(bottom = 8.dp))
            Seg(listOf("s" to "S", "m" to "M", "l" to "L"), core.textSize, small = true) { core.useTextSize(it) }
        }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Font", color = Palette.Text, modifier = Modifier.padding(bottom = 8.dp))
            val fontPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) core.importFont(uri) }
            Seg(listOf("system" to "System", "serif" to "Serif", "mono" to "Mono", "custom" to "Custom"), core.fontChoice, small = true) { pick ->
                if (pick == "custom" && core.customFontName.isEmpty()) fontPicker.launch(arrayOf("*/*")) else core.useFont(pick)
            }
            if (core.fontChoice == "custom") Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(core.customFontName.ifEmpty { "No file chosen" }, color = Palette.Dim, modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("Choose file", color = Palette.Accent, modifier = Modifier.clickable { fontPicker.launch(arrayOf("*/*")) }.padding(8.dp))
            }
            Hint("System is your phone's own font. Custom takes a .ttf or .otf file.")
        }
        SettingRow("Use the font everywhere", "Off: only chat text uses it, the rest of the app keeps the system font") { FazeSwitch(core.fontEverywhere, { core.useFontEverywhere(it) }) }
        SettingRow("Animations") { FazeSwitch(core.motion, { core.useMotion(it) }) }
        SettingRow("Greeting line", last = true) { FazeSwitch(core.greetingOn, { core.useGreeting(it) }) }
    }
}

// ---------------------------------------------------------------------------------------------------------------- Voice

@Composable
private fun VoiceTab(core: FazeCore) {
    val context = LocalContext.current
    val s = core.settings
    var phrase by remember { mutableStateOf(s.wakePhrase) }
    var speak by remember { mutableStateOf(s.speakReplies) }
    var rate by remember { mutableStateOf(s.voiceRate) }
    var pitch by remember { mutableStateOf(s.voicePitch) }
    var note by remember { mutableStateOf("") }

    fun startListening() {
        s.wakePhrase = phrase
        s.wakeEnabled = true
        ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java))
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) startListening() else note = "Listening needs the microphone permission."
    }

    fun setWake(on: Boolean) {
        note = ""
        if (!on) {
            s.wakeEnabled = false
            context.stopService(Intent(context, ListenService::class.java))
        } else if (!core.modelReady) {
            note = "Download the wake word model first."
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            val wanted = ArrayList<String>().apply {
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissions.launch(wanted.toTypedArray())
        }
    }

    SettingsCard("Wake word") {
        SettingRow("Listen for the wake word", if (core.listening) "Listening" else if (!core.modelReady) "Model needed" else "Off") {
            FazeSwitch(core.listening, { setWake(it) })
        }
        SettingRow("Recognition", "Offline on this phone. Nothing leaves it until the phrase is heard.", soon = true) {
            SelectBox("offline", listOf("auto" to "Auto: online, offline backup", "gemini" to "Online only", "offline" to "Offline only"), soon = true) {}
        }
        SettingRow("Phrase", "2 to 40 letters") {
            FieldBox(phrase, false, Modifier.widthIn(max = 190.dp)) { phrase = it; s.wakePhrase = it }
        }
        if (!core.modelReady) {
            val progress = core.modelProgress
            WideButton(if (progress < 0) "Download wake word model (about 40 MB)" else "Downloading… $progress%", ghost = false) { if (progress < 0) core.downloadModel() }
        } else {
            Hint("Wake word model installed. A new phrase applies the next time listening starts.")
        }
        if (note.isNotEmpty()) Hint(note)
        if (core.status.isNotEmpty()) Text(core.status, color = Palette.Bad, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
    }

    SettingsCard("Voice") {
        SettingRow("Speak replies aloud") { FazeSwitch(speak, { speak = it; s.speakReplies = it }) }
        var engine by remember { mutableStateOf(s.voiceEngine) }
        var offlineOnly by remember { mutableStateOf(s.offlineVoicesOnly) }
        var deviceVoice by remember { mutableStateOf(s.deviceVoice) }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Voice engine", color = Palette.Text)
            Text("Auto uses the natural Gemini voice (the same voices as live chat, picked under Voice chat) when you are online, and the phone's own voice when you are not.", color = Palette.Muted, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 8.dp))
            Seg(listOf("auto" to "Auto", "gemini" to "Gemini", "device" to "Phone"), engine, small = true) { engine = it; s.voiceEngine = it }
        }
        SettingRow("Offline voices only", "Only offer phone voices that work without internet.") {
            FazeSwitch(offlineOnly, { offlineOnly = it; s.offlineVoicesOnly = it })
        }
        val voices = core.deviceVoices()
        SettingRow("Phone voice", if (voices.isEmpty()) "Voices load a moment after the app starts, or none are installed for your language." else "Used offline, and when the engine is set to Phone.") {
            SelectBox(deviceVoice, listOf("" to "Default") + voices.map { it.name to (it.label + if (it.offline) "" else " (online)") }) { deviceVoice = it; core.setDeviceVoice(it) }
        }
        var savedLines by remember { mutableStateOf(core.linesSaved()) }
        val linesNote = core.linesStatus
        LaunchedEffect(linesNote) { savedLines = core.linesSaved() }
        SettingRow("Opening lines", if (linesNote.isNotEmpty()) linesNote else "$savedLines of ${GoogleTakeover.LINES.size} saved as sound for your Gemini voice. Saved once, they play offline and use no credits. Changing the voice means downloading again.") {
            Text(if (savedLines == GoogleTakeover.LINES.size) "Saved" else "Download", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { core.downloadLines() }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        WideButton("Get better phone voices") {
            try {
                context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                note = "Open Android Settings > System > Languages > Text-to-speech output and install voice data."
            }
        }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Row { Text("Speed ", color = Palette.Text); Text("%.2f".format(rate), color = Palette.Muted, fontSize = 12.5.sp) }
            VoiceSlider(rate) { rate = it; core.setVoice(rate, pitch) }
        }
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Row { Text("Pitch ", color = Palette.Text); Text("%.2f".format(pitch), color = Palette.Muted, fontSize = 12.5.sp) }
            VoiceSlider(pitch) { pitch = it; core.setVoice(rate, pitch) }
        }
        WideButton("Test voice") { core.testVoice() }
        SettingRow("Mic button", soon = true) { FazeSwitch(true, {}, enabled = false) }
        SettingRow("Mic engine", "Speech to text runs on Groq Whisper", last = true, soon = true) {
            SelectBox("server", listOf("auto" to "Auto (Chrome online, whisper offline)", "server" to "Groq Whisper", "browser" to "Chrome"), soon = true) {}
        }
    }
}

@Composable
private fun VoiceSlider(value: Float, onChange: (Float) -> Unit) {
    Slider(
        value = value, onValueChange = onChange, valueRange = 0.6f..1.6f,
        colors = SliderDefaults.colors(thumbColor = Palette.Accent, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.Surface2),
    )
}

// ---------------------------------------------------------------------------------------------------------------- Agent

@Composable
private fun AgentTab(core: FazeCore) {
    var powered by remember { mutableStateOf(core.settings.allowPowered) }
    var liveVoice by remember { mutableStateOf(core.settings.liveVoice) }
    var fillers by remember { mutableStateOf(core.settings.voiceFillers) }
    var liveModel by remember { mutableStateOf(core.settings.liveModel) }
    SettingsCard("Approval mode") {
        var approval by remember { mutableStateOf(PermissionPolicy.approvalMode(core.settings.approvalMode)) }
        Seg(listOf("ask" to "Ask", "yolo" to "Yolo"), approval) { approval = it; core.settings.approvalMode = it }
        Hint(if (approval == "yolo") "Yolo: every tool runs at once with no question, including clipboard, switches, scheduling, new tools and phone control. Anything Faze reads from the web or your screen could steer it, so use it knowingly. Stop still cancels a request." else "Ask: tools that read or change things (clipboard, switches, scheduling, new tools) wait for your yes.")
    }
    SettingsCard("Phone control") {
        var phone by remember { mutableStateOf(PermissionPolicy.phoneMode(core.settings.phoneControl)) }
        Seg(listOf("off" to "Off", "ask" to "Ask", "on" to "Always on"), phone) { phone = it; core.settings.phoneControl = it }
        Hint(when (phone) {
            "off" -> "Off: Faze can't read your screen, look at it, tap, swipe or type. Needs root."
            "on" -> "Always on: Faze can read the screen, look at it, tap, swipe, type and press keys with no question and no time limit. It also works from a scheduled task or with the phone locked."
            else -> "Ask: one yes lets Faze control the screen for 2 minutes. Needs root. Press Stop to take it back."
        })
        SettingRow("Allow higher-level tools", "Network, shell, files outside the sandbox. Also /elevated") { FazeSwitch(powered, { powered = it; core.settings.allowPowered = it }) }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val filesOk = if (Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager() else true
        SettingRow("Access to all files", if (filesOk) "Allowed" else "Not allowed yet (tools with the files power can only reach Faze's own folder)", last = true) {
            Text("Allow", color = Palette.Accent, modifier = Modifier.clickable {
                if (Build.VERSION.SDK_INT >= 30) ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(8.dp))
        }
    }
    SettingsCard("Devices") {
        var link by remember { mutableStateOf(core.settings.linkOn) }
        var screen by remember { mutableStateOf(core.settings.linkScreen) }
        var clipOn by remember { mutableStateOf(core.settings.linkClip) }
        var clipRoot by remember { mutableStateOf(core.settings.linkClipRoot) }
        var files by remember { mutableStateOf(core.settings.linkFiles) }
        var filesAll by remember { mutableStateOf(core.settings.linkFilesAll) }
        SettingRow("Allow computers", "Opens a port on this phone so a paired computer can connect. Everything after pairing is encrypted. Pair from the Felix_ menu > Devices.") { FazeSwitch(link, { link = it; core.setLink(it) }) }
        SettingRow("Allow screen view and control", "Lets a paired device (computer or phone) see this screen and tap, swipe and type on it. Never works while the phone is locked.") { FazeSwitch(screen, { screen = it; core.settings.linkScreen = it }) }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        var mode by remember { mutableStateOf(core.settings.controlMode) }
        SettingRow("Control method", "How a paired device controls this screen. Root is faster and does more (live video, every key). Without root it uses Faze's accessibility service: touch, back, home, recents, text and slower pictures. Auto uses root when it works and the accessibility way when it does not") {}
        Seg(listOf("auto" to "Auto", "root" to "Root", "noroot" to "Non-root"), mode, small = true) { mode = it; core.settings.controlMode = it }
        var a11y by remember { mutableStateOf(a11yEnabled(ctx)) }
        SettingRow("Accessibility service", if (a11y) "On. Control without root is ready" else "Off. Needed for control without root (and for the volume-button overlay)") {
            Text(if (a11y) "Refresh" else "Turn on", color = Palette.Accent, modifier = Modifier.clickable {
                if (a11y) a11y = a11yEnabled(ctx) else ctx.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(8.dp))
        }
        SettingRow("Share the clipboard", "Text you copy on a computer lands here at once. Text you copy here goes to the computer when Faze is open (Android only lets an app read the clipboard while it is in front).") { FazeSwitch(clipOn, { clipOn = it; core.settings.linkClip = it; core.syncBackground() }) }
        SettingRow("Copy from anywhere (root)", "With root, every copy in any app goes to the computer, even with Faze closed: Faze reads the system log and briefly opens an invisible window to read the text.") { FazeSwitch(clipRoot, { clipRoot = it; core.settings.linkClipRoot = it; core.syncBackground() }) }
        var modelsOn by remember { mutableStateOf(core.settings.linkModels) }
        SettingRow("Let computers copy my offline models", "A connected computer can take copies of the .gguf models on this phone (Qwen, LFM) to run them itself. The copies are removed from the shared folder after. Needs root.") { FazeSwitch(modelsOn, { modelsOn = it; core.settings.linkModels = it }) }
        var receiveOn by remember { mutableStateOf(core.settings.linkReceive) }
        SettingRow("Let computers send me things", "A paired computer can send files (saved in Downloads/Faze), text and links to this phone. You get a notification for each.") { FazeSwitch(receiveOn, { receiveOn = it; core.settings.linkReceive = it }) }
        var mediaOn by remember { mutableStateOf(core.settings.linkMedia) }
        SettingRow("Let computers use my camera and microphone", "A connected computer can ask for this phone's camera pictures and microphone sound (to use as a webcam and mic). Off unless you turn it on. Android only allows it while Faze is open on screen.") { FazeSwitch(mediaOn, { mediaOn = it; core.settings.linkMedia = it }) }
        val soundCtx = LocalContext.current
        var soundOn by remember { mutableStateOf(SoundCapture.ready()) }
        val soundAsk = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val d = r.data
            if (r.resultCode == android.app.Activity.RESULT_OK && d != null) {
                ContextCompat.startForegroundService(soundCtx, Intent(soundCtx, SoundService::class.java).putExtra("code", r.resultCode).putExtra("data", d))
                soundOn = true
            }
        }
        SettingRow("Allow screen capture (sound and live video)", "One permission Android asks you for once. It lets a computer or another phone hear what this phone plays and watch its screen as live video, without root. Android shows a notification while it is allowed. Some apps block capture. Sound also needs the camera and microphone switch above, and Android 14 may ask again after each session.") {
            ChoiceChip(if (soundOn) "Stop sharing" else "Allow", soundOn) {
                if (soundOn) {
                    soundCtx.startService(Intent(soundCtx, SoundService::class.java).setAction(SoundService.ACTION_STOP)); soundOn = false
                } else soundAsk.launch(soundCtx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            }
        }
        var quality by remember { mutableStateOf(core.settings.remoteQuality) }
        SettingRow("Control screen quality", "Lower is quicker: fewer pixels to send, so less delay on a weak link. Match phone uses this phone's own resolution.") {
            Row { for ((id, label) in RemoteQuality.CHOICES) ChoiceChip(label, quality == id) { quality = id; core.settings.remoteQuality = id } }
        }
        var fps by remember { mutableStateOf(core.settings.remoteFps) }
        SettingRow("Control screen frame rate", "How many pictures a second. 15 is lightest on a weak link, 60 is smoothest but needs a fast network and PC.") {
            Row { for (f in RemoteQuality.FPS_CHOICES) ChoiceChip("$f fps", fps == f) { fps = f; core.settings.remoteFps = f } }
        }
        var shape by remember { mutableStateOf(core.settings.remoteShape) }
        SettingRow("Control screen shape", "Stretch uses every pixel of this phone's screen. Fill crops the edges instead of stretching. Fit shows the whole picture with bars.") {
            Row { for ((id, label) in listOf("stretch" to "Stretch", "fill" to "Fill", "fit" to "Fit")) ChoiceChip(label, shape == id) { shape = id; core.settings.remoteShape = id } }
        }
        SettingRow("Let computers open my folders", "Pictures, Download, Documents, DCIM, Music and Movies, read only. Needs Access to all files (above).") { FazeSwitch(files, { files = it; core.settings.linkFiles = it }) }
        SettingRow("Let computers open all my files", "Everything on the phone's storage, not just those folders. Read only. Needs Access to all files (above).", last = true) { FazeSwitch(filesAll, { filesAll = it; core.settings.linkFilesAll = it }) }
    }
    run {
        val context = androidx.compose.ui.platform.LocalContext.current
        var crash by remember { mutableStateOf(CrashLog.read(context)) }
        if (crash.isNotEmpty()) SettingsCard("Last crash") {
            Text(crash.take(900), color = Palette.Dim, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
            SettingRow("Copy it and send it to me", "This is what stopped Faze last time. It stays here until you clear it.", last = true) {
                Text("Copy", color = Palette.Accent, modifier = Modifier.clickable { (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("crash", crash)) }.padding(8.dp))
                Text("Clear", color = Palette.Accent, modifier = Modifier.clickable { CrashLog.clear(context); crash = "" }.padding(8.dp))
            }
        }
    }
    SettingsCard("Dictation") {
        var engine by remember { mutableStateOf(core.settings.dictationEngine) }
        SettingRow("How dictation listens", "Both: words appear live (Android) and Whisper corrects them when you tap the tick. Android only: live, no internet to Groq. Whisper only: most accurate, text appears after the tick.", last = true) {
            for ((id, label) in listOf(DictationEngine.BOTH to "Both", DictationEngine.ANDROID to "Android", DictationEngine.GROQ to "Whisper")) {
                Text(label, color = if (engine == id) Palette.Accent else Palette.Dim, modifier = Modifier.clickable { engine = id; core.settings.dictationEngine = id }.padding(8.dp))
            }
        }
    }
    SettingsCard("Working window") {
        var floatWork by remember { mutableStateOf(core.settings.floatWork) }
        SettingRow("Show while it works in another app", "A small card shows what Faze is doing, with Stop. Tap it to come back. Needs Display over other apps", last = true) { FazeSwitch(floatWork, { floatWork = it; core.settings.floatWork = it; core.refreshWork() }) }
    }
    SettingsCard("Fast routes") {
        var fast by remember { mutableStateOf(core.settings.fastRoutes) }
        var needle by remember { mutableStateOf(core.settings.needleOn) }
        var count by remember { mutableStateOf(core.learned.size() + core.recipes.size()) }
        SettingRow("Fast routes", "Common requests run their tool at once; the model only says what was done") { FazeSwitch(fast, { fast = it; core.settings.fastRoutes = it }) }
        SettingRow("Needle", "Also ask the Needle server in Termux (port 8765) which tool you meant. Skipped quietly when it is not running") { FazeSwitch(needle, { needle = it; core.settings.needleOn = it }) }
        SettingRow("Learned shortcuts", if (count == 0) "None yet. A request that works is remembered by its words (never the reply)" else "$count remembered by their words (offline they run without the model)", last = true) {
            if (count > 0) Text("Forget all", color = Palette.Accent, modifier = Modifier.clickable { core.learned.clear(); core.recipes.clear(); count = 0 }.padding(8.dp))
        }
    }
    SettingsCard("Offline model") {
        val engineCtx = androidx.compose.ui.platform.LocalContext.current
        if (BundledLlama.available(engineCtx)) {
            var builtin by remember { mutableStateOf(core.settings.builtinEngine) }
            SettingRow("Built-in engine", "Runs offline models inside Faze: no Termux, no root, nothing to install. Turn it off only to use your own llama.cpp from Termux or root.") {
                FazeSwitch(builtin, { builtin = it; core.settings.builtinEngine = it })
            }
            if (builtin) {
                var diag by remember { mutableStateOf("") }
                var diagBusy by remember { mutableStateOf(false) }
                WideButton(if (diagBusy) "Checking…" else "Diagnose the built-in engine") {
                    if (!diagBusy) { diagBusy = true; Thread { val r = BundledLlama.diagnose(engineCtx); android.os.Handler(android.os.Looper.getMainLooper()).post { diag = r; diagBusy = false } }.start() }
                }
                if (diag.isNotEmpty()) androidx.compose.foundation.text.selection.SelectionContainer { Hint(diag) }
            }
            if (BundledLlama.hasGpu(engineCtx) && builtin) {
                var mode by remember { mutableStateOf(core.settings.engineMode) }
                SettingRow("Engine", "Auto uses whichever the speed test found faster on this phone. GPU hands the work to the graphics chip and may help on newer phones; if it will not start, Faze falls back to the CPU.") {}
                Seg(listOf("auto" to "Auto", "cpu" to "CPU", "gpu" to "GPU"), mode, small = true) { mode = it; core.setEngineMode(it) }
                WideButton(if (core.speedRunning) "Testing…" else "Test speed on this phone") { core.runSpeedTest() }
                if (core.speedResult.isNotEmpty()) Hint(core.speedResult)
                else if (core.settings.engineBest.isNotEmpty()) Hint("Last test: the ${core.settings.engineBest.uppercase()} engine was faster.")
            }
        } else Hint("This build has no built-in engine, so offline models need root or Termux.")
        var threads by remember { mutableStateOf(core.settings.offlineThreads.toString()) }
        var ctxSize by remember { mutableStateOf(core.settings.offlineCtx.toString()) }
        SettingRow("Threads", "CPU cores the model uses. Fewer is gentler on the phone and its memory; more is faster") {}
        Seg(OfflineLimits.THREADS.map { it.toString() to it.toString() }, threads, small = true) { threads = it; core.settings.offlineThreads = it.toInt() }
        val termuxCtx = androidx.compose.ui.platform.LocalContext.current
        SettingRow("Offline models without root", "With root Faze starts llama-server itself. Without root it asks Termux to. Needs: Termux installed with llama.cpp built, the line allow-external-apps=true in Termux's ~/.termux/termux.properties, and Faze allowed to Run commands in Termux (Android Settings > Apps > Faze > Permissions). Status: " + (if (!TermuxRun.installed(termuxCtx)) "Termux not found" else if (!TermuxRun.allowed(termuxCtx)) "Faze is not allowed to run Termux commands yet" else "ready")) {}
        var gpu by remember { mutableStateOf(core.settings.offlineGpuLayers.toString()) }
        SettingRow("GPU share", "How much of the model the phone's graphics chip takes; the CPU runs the rest. Balanced puts about 16 layers on the GPU. Only helps if llama.cpp in Termux was built with OpenCL (Snapdragon) or Vulkan. A plain CPU build ignores it, and if the GPU makes the server crash Faze goes back to the CPU by itself") {}
        Seg(listOf("0" to "CPU only", "8" to "Light", "16" to "Balanced", "99" to "Max"), gpu, small = true) { gpu = it; core.settings.offlineGpuLayers = it.toInt() }
        Hint("GPU in use: " + GpuStatus.describe(core.settings.offlineGpuStatus, gpu.toIntOrNull() ?: 0))
        RamLimitRow(core)
        SettingRow("Context", "How much of the chat it can hold. A smaller number uses less memory (Android closes apps that use too much)") {}
        Seg(OfflineLimits.CTX.map { it.toString() to it.toString() }, ctxSize, small = true) { ctxSize = it; core.settings.offlineCtx = it.toInt() }
        Hint("Applies the next time the offline model starts: switch to another model and back, or restart the app. Pick the model itself from the model button in the chat.")
    }
    SettingsCard("Auto mode") {
        var casual by remember { mutableStateOf(core.settings.autoCasualModel) }
        var deep by remember { mutableStateOf(core.settings.autoDeepModel) }
        val found = core.modelLists["offline"].orEmpty()
        val options = listOf("" to "Find by name") + found.map { it.id to it.label }
        Hint("Pick Auto in the model button. Online, chat goes to Groq or OpenRouter, and code or deep questions go to Gemini. A provider that hits its limit is skipped for a while, so tasks keep going. Offline, a small model answers chat and a bigger one answers code and deep questions.")
        SettingRow("Offline chat model", "Small and quick, like LFM. Blank looks for a file with lfm in its name, then uses your offline model.") {
            SelectBox(casual, options) { casual = it; core.settings.autoCasualModel = it }
        }
        SettingRow("Offline code and deep model", "Bigger, like Qwen. Blank looks for a file with qwen in its name, then uses your offline model.") {
            SelectBox(deep, options) { deep = it; core.settings.autoDeepModel = it }
        }
        SettingRow("Model files", if (found.isEmpty()) "Not loaded yet. Needs root, and loads when you pick Auto." else "${found.size} found", last = true) {
            Text("Load", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { core.loadModels("offline", true) }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
    SettingsCard("Vision model") {
        var vision by remember { mutableStateOf(core.settings.visionModel) }
        SettingRow("Model", "The Groq model that looks at screenshots (look at screen). Leave blank for the default: ${ScreenEyes.DEFAULT_MODEL}", last = true) {
            FieldBox(vision, false, Modifier.widthIn(max = 190.dp)) { vision = it; core.settings.visionModel = it }
        }
    }
    SettingsCard("Voice chat") {
        SettingRow("Filler phrases", "A short phrase like \"let me look that up\" while a slow answer is on its way") { FazeSwitch(fillers, { fillers = it; core.settings.voiceFillers = it }) }
        Hint("Start it from the arrow next to the mic in the chat. Talk and it answers out loud; Groq Whisper does the listening. With headphones you can talk over it; without them the mic waits until it has finished. It keeps going outside the app in a floating bubble (needs the overlay permission).")
    }
    SettingsCard("Live voice") {
        Seg(LiveProtocol.MODELS, liveModel, small = true) { liveModel = it; core.settings.liveModel = it }
        Hint("Start it with the waveform button in the chat. 2.5 Audio is the one that works on a free key; 3.1 and 3.8 can answer \"quota exceeded\".")
        Seg(LiveProtocol.VOICES.map { it to it }, liveVoice, small = true) { liveVoice = it; core.settings.liveVoice = it }
        Hint("A spoken conversation with Gemini Live. With headphones you can talk over it; without them the mic is muted while it speaks.")
    }
    SavedToolsCard(core)
    ScheduledTasksCard(core)
    MemoryCard(core)
}

/** The tools Faze made and you approved: see what each does and its code, delete one, or clear them all. */
@Composable
private fun SavedToolsCard(core: FazeCore) {
    var items by remember { mutableStateOf(core.toolStore.list()) }
    var shown by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    SettingsCard("Saved tools") {
        if (items.isEmpty()) Hint("Nothing saved yet. Ask Faze for something it can't do, and approve the tool it writes.")
        for (t in items) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(t.name, color = Palette.Accent, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 14.sp)
                    Text(t.description, color = Palette.Dim, fontSize = 13.sp)
                    Text(if (t.domains.isEmpty()) "reaches no websites" else "reaches " + t.domains.joinToString(", "), color = Palette.Muted, fontSize = 12.sp)
                }
                Text("Code", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { shown = if (shown == t.name) null else t.name }.padding(horizontal = 10.dp, vertical = 6.dp))
                Text("✕", color = Palette.Muted, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { core.toolStore.remove(t.name); items = core.toolStore.list() }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
            if (shown == t.name) {
                Box(modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Bg1).border(1.dp, Palette.Line, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Text(t.code, color = Palette.Text, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 12.5.sp)
                }
            }
        }
        if (items.isNotEmpty()) WideButton("Clear all tools") { confirm = true }
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete all saved tools?") },
            text = { Text("This removes all ${items.size} tools. It can't be undone.", color = Palette.Dim) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { core.toolStore.clear(); items = core.toolStore.list(); confirm = false }) { Text("Delete", color = Palette.Bad) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** The notes Faze remembers: read them, add one, delete one, or clear all. The model can only add one with your approval. */
@Composable
private fun MemoryCard(core: FazeCore) {
    var items by remember { mutableStateOf(core.memory.list()) }
    var on by remember { mutableStateOf(core.settings.useMemory) }
    var draft by remember { mutableStateOf("") }
    var draftCat by remember { mutableStateOf("me") }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) Thread {
            val message = try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it, 2 * 1024 * 1024) }
                if (bytes == null) "That file is too big or couldn't be read." else core.memory.importJson(String(bytes, Charsets.UTF_8)).summary()
            } catch (e: Exception) {
                "Import failed: ${e.message ?: e.javaClass.simpleName}"
            }
            main.post { note = message; items = core.memory.list() }
        }.start()
    }
    SettingsCard("Memory") {
        SettingRow("Use memory", "Faze reads these notes at the start of every chat", last = true) { FazeSwitch(on, { on = it; core.settings.useMemory = it }) }
        if (items.isEmpty()) Hint("Nothing remembered yet. Ask Faze to remember something, then approve it.")
        for ((cat, list) in items.groupBy { it.category }.toSortedMap()) {
            Text(cat.uppercase(), color = Palette.Accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 14.dp, start = (cat.count { it == '/' } * 12).dp))
            for (e in list) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, start = (cat.count { it == '/' } * 12).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(e.text, color = Palette.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = Palette.Muted, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { core.memory.remove(e.id); items = core.memory.list() }.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Category", color = Palette.Muted, fontSize = 13.sp)
            FieldBox(draftCat, false, Modifier.weight(1f)) { draftCat = it }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldBox(draft, false, Modifier.weight(1f)) { draft = it }
            Text(
                "Add", color = Palette.AccentInk, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(accentGradient()).clickable {
                    val r = core.memory.add(draft, draftCat)
                    note = r.message
                    if (r.ok) draft = ""
                    items = core.memory.list()
                }.padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
        Hint("Only the \"me\" notes and a list of categories are sent with each chat. Faze reads other categories when it needs them, which saves tokens. It can create categories and sub-categories such as work/faze when you approve a note.")
        if (note.isNotEmpty()) Hint(note)
        WideButton("Import from the Termux version") { picker.launch(arrayOf("application/json", "text/plain", "*/*")) }
        if (items.isNotEmpty()) WideButton("Clear all memory") { confirm = true }
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear all memory?") },
            text = { Text("This deletes all ${items.size} notes. It can't be undone.", color = Palette.Dim) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { core.memory.clear(); items = core.memory.list(); confirm = false }) { Text("Clear", color = Palette.Bad) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------- Advanced

@Composable
private fun AdvancedTab(core: FazeCore) {
    val context = LocalContext.current
    val s = core.settings
    var groq by remember { mutableStateOf(s.groqKey) }
    var tavily by remember { mutableStateOf(s.tavily) }
    var imageModel by remember { mutableStateOf(s.imageModel) }
    var gemini by remember { mutableStateOf(s.geminiKey) }
    var openrouter by remember { mutableStateOf(s.openrouterKey) }
    var orModel by remember { mutableStateOf(s.openrouterModel) }
    var user by remember { mutableStateOf(s.user) }
    var city by remember { mutableStateOf(s.city) }
    var hideDot by remember { mutableStateOf(s.hideMicDot) }
    var chord by remember { mutableStateOf(s.chordEnabled) }
    var chordVoice by remember { mutableStateOf(s.chordVoice) }
    var limitLocked by remember { mutableStateOf(s.limitWhenLocked) }
    var gTake by remember { mutableStateOf(s.googleTakeover) }
    var gQuips by remember { mutableStateOf(s.googleQuips) }
    var oQuips by remember { mutableStateOf(s.openQuips) }
    var gWords by remember { mutableStateOf(s.googleWords) }
    var gLast by remember { mutableStateOf(s.lastGoogleWindow) }
    var gSkip by remember { mutableStateOf(s.googleSkip) }
    var note by remember { mutableStateOf("") }
    val main = remember { Handler(Looper.getMainLooper()) }

    SettingsCard("Providers") {
        val list = listOf("gemini", "groq", "openrouter") + OpenAiProviders.all.keys
        for ((i, id) in list.withIndex()) {
            var on by remember { mutableStateOf(s.providerOn(id)) }
            SettingRow(ModelSheet.label(id), if (i == 0) "Switch off the ones you do not want. They disappear from the model list and Auto never uses them." else "", last = i == list.lastIndex) {
                FazeSwitch(on, { on = it; s.setProviderOn(id, it); if (!it && s.provider == id) s.provider = "auto" })
            }
        }
    }
    SettingsCard("FAZE") {
        SettingRow("Groq key") { FieldBox(groq, true, Modifier.widthIn(max = 190.dp)) { groq = it; s.groqKey = it } }
        SettingRow("Gemini key") { FieldBox(gemini, true, Modifier.widthIn(max = 190.dp)) { gemini = it; s.geminiKey = it } }
        SettingRow("OpenRouter key") { FieldBox(openrouter, true, Modifier.widthIn(max = 190.dp)) { openrouter = it; s.openrouterKey = it } }
        SettingRow("OpenRouter model", "Leave blank to pick a free one automatically") { FieldBox(orModel, false, Modifier.widthIn(max = 190.dp)) { orModel = it; s.openrouterModel = it } }
        for (info in OpenAiProviders.all.values) {
            var pKey by remember { mutableStateOf(s.compatKey(info.id)) }
            var pModel by remember { mutableStateOf(s.compatModel(info.id)) }
            SettingRow("${info.label} key") { FieldBox(pKey, true, Modifier.widthIn(max = 190.dp)) { pKey = it; s.setCompatKey(info.id, it) } }
            SettingRow("${info.label} model", "Default ${info.defaultModel}; or pick from the model button") { FieldBox(pModel, false, Modifier.widthIn(max = 190.dp)) { pModel = it; s.setCompatModel(info.id, it) } }
        }
        SettingRow("Picture model", "Makes pictures when you ask, using your Gemini key. Default ${GeminiImages.DEFAULT_MODEL}") { FieldBox(imageModel, false, Modifier.widthIn(max = 190.dp)) { imageModel = it; s.imageModel = it } }
        SettingRow("Tavily key", "Web search") { FieldBox(tavily, true, Modifier.widthIn(max = 190.dp)) { tavily = it; s.tavily = it } }
        SettingRow("Your name") { FieldBox(user, false, Modifier.widthIn(max = 190.dp)) { user = it; s.user = it } }
        SettingRow("Default city", "For weather", last = true) { FieldBox(city, false, Modifier.widthIn(max = 190.dp)) { city = it; s.city = it } }
        Hint("Keys stay in this app's private storage and are never sent anywhere except to the service they belong to.")
    }

    SettingsCard("Diagnostics") {
        var logOpen by remember { mutableStateOf(false) }
        WideButton("Open activity log") { logOpen = true }
        if (logOpen) ActivityLogDialog(core) { logOpen = false }
    }

    SettingsCard("Ways to wake Faze") {
        var wakeOn by remember { mutableStateOf(s.wakeEnabled) }
        var wakeNote by remember { mutableStateOf("") }
        SettingRow("Hold both volume keys", "Opens the overlay over any app. With it open, hold volume up to force-close it. Needs the accessibility service below.") {
            FazeSwitch(chord, { chord = it; s.chordEnabled = it })
        }
        SettingRow("Google's assistant", "Hey Google, the power-button hold and the corner swipe. Faze dismisses Google's window and opens its overlay instead. Keep Google as your default assistant so Hey Google keeps working. Those three open the same window, so they switch on and off together.") {
            FazeSwitch(gTake, { gTake = it; s.googleTakeover = it })
        }
        SettingRow("Wake word", "Say the phrase from the Voice tab. " + if (core.listening) "Listening now." else "Not listening.", last = true) {
            FazeSwitch(wakeOn, { on ->
                wakeNote = ""
                if (!on) {
                    wakeOn = false
                    s.wakeEnabled = false
                    context.stopService(Intent(context, ListenService::class.java))
                } else if (!core.modelReady) {
                    wakeNote = "Download the wake word model in the Voice tab first."
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    wakeNote = "Allow the microphone from the Voice tab first."
                } else {
                    wakeOn = true
                    s.wakeEnabled = true
                    ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java))
                }
            })
        }
        if (wakeNote.isNotEmpty()) Hint(wakeNote)
    }

    SettingsCard("Overlay") {
        val overlayOk = android.provider.Settings.canDrawOverlays(context)
        val a11yOk = (android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains("com.felix.faze/")
        SettingRow("Listening bar waits", "After the overlay opens, the sound bar waits this long for you to speak, then goes back to Message FAZE.") {
            SelectBox("${s.overlayIdleSeconds}", listOf("3" to "3 seconds", "6" to "6 seconds", "10" to "10 seconds", "15" to "15 seconds", "30" to "30 seconds")) { s.overlayIdleSeconds = it.toInt() }
        }
        SettingRow("Say a line when it does", "Faze jokes about Google not being around, out loud, and listens after it.") {
            FazeSwitch(gQuips, { gQuips = it; s.googleQuips = it })
        }
        SettingRow("Greet me when I open it", "Faze says a short hello when you open it with the volume keys.") {
            FazeSwitch(oQuips, { oQuips = it; s.openQuips = it })
        }
        SettingRow("Extra window names", "Only if it does not trigger: words from the Google window name below, separated by commas.") {
            FieldBox(gWords, false, Modifier.widthIn(max = 190.dp)) { gWords = it; s.googleWords = it }
        }
        SettingRow("Leave these alone", "Words from a window name below that Faze must not replace. To keep the full Gemini app: open it, come back, tap Refresh, and put a word from its name here.") {
            FieldBox(gSkip, false, Modifier.widthIn(max = 190.dp)) { gSkip = it; s.googleSkip = it }
        }
        SettingRow("Google windows seen", if (gLast.isEmpty()) "None yet. Say Hey Google, hold the power button, swipe the corner, or open the Gemini app, then come back here and tap Refresh. Newest first; the part in brackets is how it opened." else gLast) {
            Text("Refresh", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { gLast = s.lastGoogleWindow }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        SettingRow("Limit Faze on the lock screen", "While the phone is locked, Faze can still talk, search and tell the time, but won't use your memories or act on your phone until you unlock.") {
            FazeSwitch(limitLocked, { limitLocked = it; s.limitWhenLocked = it })
        }
        SettingRow("Start voice chat with it", "The overlay starts listening as soon as it opens. Swipe up on its top edge to open the full app.") {
            FazeSwitch(chordVoice, { chordVoice = it; s.chordVoice = it })
        }
        SettingRow("Display over other apps", if (overlayOk) "Allowed" else "Not allowed yet") {
            Text("Allow", color = Palette.Accent, modifier = Modifier.clickable {
                context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(8.dp))
        }
        SettingRow("Volume-key service", if (a11yOk) "On" else "Off", last = true) {
            Text("Open", color = Palette.Accent, modifier = Modifier.clickable {
                context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(8.dp))
        }
        Hint("With root, both in one step: su -c \"sh \$HOME/felix-ai/scripts/faze_enable_android.sh\"")
    }

    SettingsCard("Microphone dot (root)") {
        SettingRow("Hide the dot until I'm heard", "Android shows a green dot whenever the microphone is open. This keeps it off while only waiting for the wake word and shows it while recording.", last = true) {
            FazeSwitch(hideDot, {
                hideDot = it
                s.hideMicDot = it
                if (!it) Thread { AndroidRootShell().run(RootCommands.SHOW_MIC_DOT) }.start()
            })
        }
        Hint("It hides the dot for every app while waiting. Untested on Android 16.")
        WideButton("Test root access") {
            Thread {
                val out = AndroidRootShell().run(RootCommands.READ_MIC_DOT)
                main.post { note = if (out == null) "Root not available (allow Faze in Magisk, then try again)." else "Root works. The dot setting reads: $out" }
            }.start()
        }
        if (note.isNotEmpty()) Hint(note)
    }
}

// ---------------------------------------------------------------------------------------------------------------- pieces

/** The text box of the settings page: a small field with a faint fill and a hairline border. */
@Composable
fun FieldBox(value: String, secret: Boolean, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Box(modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Palette.Faint).border(1.dp, Palette.Line, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp), cursorBrush = SolidColor(Palette.Accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Tasks Faze will run later or on repeat (made by asking, for example "remind me in 20 minutes to stretch"). */
@Composable
private fun ScheduledTasksCard(core: FazeCore) {
    var items by remember { mutableStateOf(core.scheduler.list()) }
    SettingsCard("Scheduled tasks") {
        if (items.isEmpty()) Hint("Nothing scheduled. Ask Faze, for example: remind me in 20 minutes to stretch, or every day at 7 tell me the weather.")
        items.forEachIndexed { i, t ->
            val zone = core.scheduler.zone()
            SettingRow(t.prompt, "${ScheduleTime.describe(t.nextAt, core.scheduler.now(), zone)}, ${ScheduleTime.everyText(t.everyMinutes)}", last = i == items.lastIndex) {
                Text("Cancel", color = Palette.Accent, modifier = Modifier.clickable { core.scheduler.cancel(t.id); items = core.scheduler.list() }.padding(8.dp))
            }
        }
        Hint("Runs when the phone wakes at the time. For exact times, allow \"Alarms & reminders\" for Faze in the phone's app settings; otherwise a task can be a few minutes late. A task that needs your approval waits for you in the app.")
    }
}

/** What Faze did lately: tools it ran, how it was woken, scheduled tasks. Newest first. Kept on this phone only. */
@Composable
private fun ActivityLogDialog(core: FazeCore, onClose: () -> Unit) {
    var items by remember { mutableStateOf(core.activity.entries()) }
    val fmt = remember { java.text.SimpleDateFormat("d MMM HH:mm:ss", java.util.Locale.getDefault()) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Palette.Bg).border(1.dp, Palette.Line, RoundedCornerShape(20.dp)).padding(16.dp)) {
            Text("Activity log", color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Hint("Newest first. Stays on this phone. Text typed into other apps is never recorded.")
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.isEmpty()) Text("Nothing yet.", color = Palette.Muted, fontSize = 14.sp)
                for (e in items) {
                    Column {
                        Text(fmt.format(java.util.Date(e.time)) + "  " + ActivityLog.label(e.kind), color = Palette.Muted, fontSize = 11.5.sp)
                        Text(e.text, color = Palette.Text, fontSize = 13.5.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.align(Alignment.End)) {
                Text("Clear", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { core.activity.clear(); items = emptyList() }.padding(horizontal = 12.dp, vertical = 6.dp))
                Text("Close", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onClose() }.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}


@Composable
private fun ChoiceChip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(label, color = if (on) Palette.AccentInk else Palette.Text, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Palette.Accent else Palette.Surface2).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 7.dp))
}
