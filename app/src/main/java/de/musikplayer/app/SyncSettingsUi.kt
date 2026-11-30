package de.musikplayer.app

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val SYNCTHING_PKG = "com.github.catfriend1.syncthingfork"
private const val SYNCTHING_FDROID = "https://f-droid.org/packages/com.github.catfriend1.syncthingfork/"

private const val SYNC_MODE_INFO =
    "Abgleich: Du startest ihn selbst (Meine Geräte › Abgleichen) und wählst, was kopiert, übernommen oder neu geordnet wird.\n\n" +
        "Syncthing: Ein kostenloses Programm (Open Source, kein Konto, keine Cloud, kein Speicherlimit) hält den Musikordner auf Handy und PC " +
        "von selbst gleich – direkt von Gerät zu Gerät, sobald beide an sind (unterwegs auch über Tailscale). Neue, umbenannte und verschobene " +
        "Lieder kommen auf der anderen Seite an, Playlists als Dateien im Ordner „Playlists“ auch.\n\n" +
        "Wichtig: Gelöschtes wird auch auf der anderen Seite gelöscht. Deshalb in Syncthing bei beiden Geräten den Papierkorb einschalten " +
        "(Dateiversionierung „Papierkorb“, 30 Tage) – die PC-App kann das für den PC selbst einstellen. In dieser App gelöschte Lieder kommen " +
        "wie immer zuerst in den App-Papierkorb.\n\nKlang-IDs gelten in beiden Arten (Duplikate, Erkennung)."

/** Optionen › Abgleich & Sync: wie Handy und PC gleich bleiben, Syncthing einrichten, Klang-IDs, unterwegs (Tailscale). */
@Composable
fun SyncSettingsPage(vm: MusicViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    var mode by remember { mutableIntStateOf(Store.syncMode) }
    var folder by remember { mutableStateOf(PlaylistFiles.root().path) }
    var tick by remember { mutableIntStateOf(0) }
    val installed = remember(tick) { ctx.packageManager.getLaunchIntentForPackage(SYNCTHING_PKG) != null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = uri?.let { treeToPath(it) } ?: return@rememberLauncherForActivityResult
        Store.setSyncFolder(ctx, path); folder = path
        vm.importPlaylistFiles()
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader("Abgleich & Sync", onBack, info = SYNC_MODE_INFO)
        // Zwei Arten als Karten – gewählt = orange umrandet
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(Modifier.weight(1f), mode == 0, Icons.Filled.SyncAlt, "Abgleich", "Du startest, du wählst aus") {
                mode = 0; Store.setSyncMode(ctx, 0)
            }
            ModeCard(Modifier.weight(1f), mode == 1, Icons.Filled.Sync, "Syncthing", "Ordner bleibt von selbst gleich") {
                mode = 1; Store.setSyncMode(ctx, 1); vm.importPlaylistFiles()
            }
        }
        if (mode == 1) {
            SettingRow(Icons.Filled.FolderOpen, "Gemeinsamer Ordner", sub = folder, onClick = { pick.launch(null) })
            // Einrichten in drei Schritten (Haken = erledigt, soweit die App das sehen kann)
            StepRow(1, "Syncthing installieren", done = installed) {
                if (installed) TextButton(onClick = { ctx.packageManager.getLaunchIntentForPackage(SYNCTHING_PKG)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) { Text("Öffnen", color = ORANGE) }
                else TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SYNCTHING_FDROID)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); tick++ }) {
                    Icon(Icons.Filled.Download, null, Modifier.size(16.dp)); Text(" F-Droid", color = ORANGE)
                }
            }
            StepRow(2, "Ordner „${java.io.File(folder).name}“ mit dem PC teilen", icon = Icons.Filled.Share)
            StepRow(3, "Papierkorb an: Dateiversionierung „Papierkorb“, 30 Tage", icon = Icons.Filled.DeleteOutline)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        SoundIdStatus()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        TailscaleSection(remember { Devices.myAddresses() })
    }
}

@Composable
private fun ModeCard(modifier: Modifier, selected: Boolean, icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Column(
        modifier.border(if (selected) 2.dp else 1.dp, if (selected) ORANGE else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(32.dp), tint = if (selected) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = if (selected) FontWeight.Bold else null, modifier = Modifier.padding(top = 6.dp))
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StepRow(n: Int, text: String, done: Boolean = false, icon: ImageVector? = null, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (done) Icon(Icons.Filled.CheckCircle, null, Modifier.size(22.dp), tint = Color(0xFF66BB6A))
        else Text("$n", Modifier.size(22.dp), textAlign = TextAlign.Center, color = ORANGE, fontWeight = FontWeight.Bold)
        if (icon != null) Icon(icon, null, Modifier.padding(start = 8.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
        action()
    }
}

/** Ordner-Auswahl (Android) → Dateipfad: „primary:Music“ → /storage/emulated/0/Music, „1234-ABCD:Music“ → /storage/1234-ABCD/Music. */
private fun treeToPath(uri: Uri): String? = try {
    val id = DocumentsContract.getTreeDocumentId(uri)
    val vol = id.substringBefore(':'); val rel = id.substringAfter(':', "")
    val base = if (vol.equals("primary", true)) Environment.getExternalStorageDirectory().path else "/storage/$vol"
    if (rel.isEmpty()) base else "$base/$rel"
} catch (e: Exception) { null }
