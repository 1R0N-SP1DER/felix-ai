package com.felix.faze

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The services FAZE can read for you. GitHub first; more join this list later. */
@Composable
fun ConnectionsScreen(core: FazeCore, onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    val clip = LocalClipboardManager.current
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        PageHeader("Connections", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Surface2).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GitHub", color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Text("Lets FAZE read your repos so you can ask it to audit one, explain a project, or check recent commits and issues. Read only: it cannot change anything.", color = Palette.Dim, fontSize = 13.sp)
                if (core.ghUser.isNotEmpty() || core.settings.githubToken.isNotEmpty()) {
                    Text("Connected" + if (core.ghUser.isNotEmpty()) " as ${core.ghUser}" else "", color = Palette.Ok, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Try: \"audit my felix-ai repo\" or \"what did I change last in my repos?\"", color = Palette.Muted, fontSize = 12.sp)
                    WideButton("Disconnect") { core.disconnectGithub() }
                } else {
                    val code = core.ghCode
                    if (code != null) {
                        Text("Your code", color = Palette.Dim, fontSize = 12.sp)
                        Text(code.userCode, color = Palette.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, letterSpacing = 4.sp,
                            modifier = Modifier.clickable { clip.setText(AnnotatedString(code.userCode)) })
                        WideButton("Open github.com and enter it") { clip.setText(AnnotatedString(code.userCode)); uri.openUri(code.uri) }
                        Text("The code is copied when you tap it. On GitHub, paste it, press Continue, then Authorize.", color = Palette.Muted, fontSize = 12.sp)
                        Text("Cancel", color = Palette.Dim, modifier = Modifier.clickable { core.cancelGithub() }.padding(vertical = 8.dp))
                    } else WideButton("Connect GitHub") { core.connectGithub() }
                    if (core.ghStatus.isNotEmpty()) Text(core.ghStatus, color = if (core.ghStatus.startsWith("Type") || core.ghStatus.startsWith("Asking")) Palette.Dim else Palette.Bad, fontSize = 13.sp)
                    if (GITHUB_CLIENT_ID.isBlank()) {
                        var id by remember { mutableStateOf(core.settings.githubClientId) }
                        Text("Setup, one time: create a free GitHub app at github.com/settings/apps/new, tick \\"Enable Device Flow\\", give it read-only access to Contents, Metadata and Issues, then paste its Client ID here.", color = Palette.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        FieldBox(id, false, Modifier.fillMaxWidth()) { id = it; core.settings.githubClientId = it }
                    }
                }
            }
            Hint("More connections will appear here later.")
        }
    }
}
