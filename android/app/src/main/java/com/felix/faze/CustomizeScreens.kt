package com.felix.faze

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun readPicked(context: android.content.Context, uri: android.net.Uri): Pair<String, ByteArray>? = try {
    var name = "file"
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    if (bytes == null || bytes.size > 5_000_000) null else name to bytes
} catch (e: Exception) { null }

@Composable
private fun TextArea(value: String, hint: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Faint).border(1.dp, Palette.Line, RoundedCornerShape(10.dp)).padding(12.dp)) {
        if (value.isEmpty()) Text(hint, color = Palette.Muted, fontSize = 14.sp)
        BasicTextField(value, onChange, textStyle = TextStyle(color = Palette.Text, fontSize = 15.sp), cursorBrush = SolidColor(Palette.Accent), modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp))
    }
}

/** Tone presets and the person's own standing instructions. */
@Composable
fun PersonalityScreen(core: FazeCore, onBack: () -> Unit) {
    var tone by remember { mutableStateOf(core.settings.personalityTone.ifEmpty { "default" }) }
    var custom by remember { mutableStateOf(core.settings.personalityCustom) }
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        PageHeader("Personality", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val pctx = androidx.compose.ui.platform.LocalContext.current
            var note by remember { mutableStateOf("") }
            val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    val f = readPicked(pctx, uri)
                    val t = if (f == null) "" else Customization.parsePersonality(String(f.second, Charsets.UTF_8))
                    if (t.isBlank()) note = "Could not read a personality from that file." else { custom = t; core.settings.personalityCustom = t; note = "Imported ${f?.first}." }
                }
            }
            Text("How FAZE talks to you. It applies to every chat, typed or spoken.", color = Palette.Dim, fontSize = 13.sp)
            WideButton("Import a personality file (.md)") { pick.launch(arrayOf("*/*")) }
            if (note.isNotEmpty()) Text(note, color = Palette.Dim, fontSize = 13.sp)
            for (t in Customization.TONES) {
                val sel = t.id == tone
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface2).border(1.dp, if (sel) Palette.Accent else Palette.Surface2, RoundedCornerShape(14.dp))
                    .clickable { tone = t.id; core.settings.personalityTone = t.id }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(t.label, color = if (sel) Palette.Accent else Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    if (t.line.isNotEmpty()) Text(t.line, color = Palette.Dim, fontSize = 12.sp)
                }
            }
            Text("Your own instructions", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            TextArea(custom, "For example: call me boss, never use emojis, always explain code line by line.") { custom = it; core.settings.personalityCustom = it }
        }
    }
}

/** Named instruction sets that can be switched on and off. */
@Composable
fun SkillsScreen(core: FazeCore, onBack: () -> Unit) {
    val skills = remember { mutableStateListOf<Skill>().also { it.addAll(Customization.decode(core.settings.skillsJson)) } }
    var editing by remember { mutableStateOf<Int?>(null) }
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    fun save() { core.settings.skillsJson = Customization.encode(skills) }
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        PageHeader("Skills", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("A skill is a set of instructions FAZE follows when its situation comes up. Import Claude skills (a SKILL.md file or a skill .zip) or write your own, and switch them on and off any time.", color = Palette.Dim, fontSize = 13.sp)
            skills.forEachIndexed { i, s ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, color = if (s.on) Palette.Text else Palette.Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        FazeSwitch(s.on, { skills[i] = Skill(s.name, s.text, it, s.description); save() })
                    }
                    Text(s.description.ifBlank { s.text }, color = Palette.Dim, fontSize = 13.sp, maxLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Edit", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { editing = i; name = s.name; text = s.text }.padding(horizontal = 10.dp, vertical = 8.dp))
                        Text("Delete", color = Palette.Bad, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { skills.removeAt(i); save() }.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                }
            }
            val sctx = androidx.compose.ui.platform.LocalContext.current
            var note by remember { mutableStateOf("") }
            val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                var added = 0
                for (u in uris) {
                    val f = readPicked(sctx, u) ?: continue
                    for (sk in Customization.skillsFromBytes(f.first, f.second)) {
                        val at = skills.indexOfFirst { it.name.equals(sk.name, true) }
                        if (at >= 0) skills[at] = sk else skills.add(sk)
                        added++
                    }
                }
                if (added > 0) save()
                note = if (added > 0) "Imported $added skill" + (if (added == 1) "." else "s.") else "No skill found. Pick a SKILL.md or a skill .zip."
            }
            WideButton("Import skills (SKILL.md or .zip)") { pick.launch(arrayOf("*/*")) }
            if (note.isNotEmpty()) Text(note, color = Palette.Dim, fontSize = 13.sp)
            if (editing == null) WideButton("Write a skill yourself") { editing = -1; name = ""; text = "" }
            else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (editing == -1) "New skill" else "Edit skill", color = Palette.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                FieldBox(name, false, Modifier.fillMaxWidth()) { name = it }
                TextArea(text, "What should FAZE do, and when?") { text = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Save", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                        if (name.isNotBlank() && text.isNotBlank()) {
                            val e = editing ?: -1
                            if (e >= 0 && e < skills.size) skills[e] = Skill(name.trim(), text.trim(), skills[e].on, skills[e].description) else skills.add(Skill(name.trim(), text.trim()))
                            save(); editing = null
                        }
                    }.padding(horizontal = 12.dp, vertical = 10.dp))
                    Text("Cancel", color = Palette.Dim, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { editing = null }.padding(horizontal = 12.dp, vertical = 10.dp))
                }
            }
            if (skills.isEmpty() && editing == null) Text("Ideas: \"Code review: check for bugs, security and naming, then give three fixes.\" or \"Email: short, friendly, sign off with Felix.\"", color = Palette.Muted, fontSize = 12.sp)
        }
    }
}
