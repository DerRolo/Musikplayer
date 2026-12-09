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
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Wifi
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
        "Syncthing (in der App eingebaut, kostenlos, kein Konto, keine Cloud, kein Speicherlimit) hält den Musikordner auf Smartphone und PC " +
        "von selbst gleich – direkt von Gerät zu Gerät, sobald beide an sind. Neue, umbenannte und verschobene Lieder kommen drüben an, " +
        "Playlists als Dateien im Ordner „Playlists“ auch. Verbinden: einmal „Mit PC verbinden“ (PC-App muss offen und gekoppelt sein).\n\n" +
        "Gelöschtes wird auch drüben gelöscht – es landet aber 30 Tage im Papierkorb (wird beim Verbinden auf beiden Seiten eingeschaltet). " +
        "„Nur im WLAN“ und „Nur beim Laden“ legen fest, wann übertragen wird.\n\n" +
        "Haken „eingerichtet“ heißt: Smartphone und PC kennen sich. Die Verbindung selbst besteht nur, solange synchronisiert wird (bei ausgeschalteter Automatik ruht sie) – dafür gibt es oben „Jetzt synchronisieren“.\n\nKlang-IDs gelten in beiden Arten."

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
    var inboxOpen by remember { mutableStateOf(false) }
    var devOpen by remember { mutableStateOf(false) }
    if (devOpen) { DevicesPage { devOpen = false }; return }
    if (inboxOpen) { PcInboxPage(vm) { inboxOpen = false }; return }
    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader("Synchronisation", onBack, info = SYNC_MODE_INFO)
        // was gerade läuft, „Jetzt abgleichen“, Eingang am PC
        SyncActivityCard { inboxOpen = true }
        PairingSection { devOpen = true }
        SyncConflictSection()
        LibCompareSection()
        // Zwei Arten als Karten – gewählt = orange umrandet
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(Modifier.weight(1f), mode == 0, Icons.Filled.SyncAlt, "Abgleich", "Du startest, du wählst aus") {
                mode = 0; Store.setSyncMode(ctx, 0); SyncEngine.stop()
            }
            ModeCard(Modifier.weight(1f), mode == 1, Icons.Filled.Sync, "Syncthing", "Ordner bleibt von selbst gleich") {
                mode = 1; Store.setSyncMode(ctx, 1); vm.importPlaylistFiles()
                // eingebautes Syncthing läuft im Dienst „Für meine Geräte erreichbar“
                if (!Store.devReachable) Store.setDevReachable(ctx, true)
                DeviceService.start(ctx); SyncEngine.start(ctx)
            }
        }
        if (mode == 1) {
            SettingRow(Icons.Filled.FolderOpen, "Gemeinsamer Ordner", sub = folder, onClick = { pick.launch(null) })
            if (!SyncEngine.available(ctx)) Text(
                "Syncthing ist für dieses Smartphone nicht in der App enthalten (nur 64-Bit-Smartphones).",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)
            ) else SyncthingStatus(ctx) { devOpen = true }
            if (installed) StepRow(0, "Syncthing-Fork wird nicht mehr gebraucht – nach dem Verbinden deinstallieren", icon = Icons.Filled.DeleteOutline) {
                TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$SYNCTHING_PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); tick++ }) { Text("Entfernen", color = ORANGE) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        FastSyncRow()
        AutoSyncRow()
        SoundIdStatus()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        SyncLog()
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        TailscaleSection(remember { Devices.myAddresses() })
    }
}

/** Eingebautes Syncthing: läuft?, mit PC verbunden?, Fortschritt, Pause, Bedingungen, „Mit PC verbinden“. */
@Composable
private fun SyncthingStatus(ctx: android.content.Context, onPair: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var st by remember { mutableStateOf<SyncEngine.State?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var wifi by remember { mutableStateOf(Store.stWifiOnly) }
    var charge by remember { mutableStateOf(Store.stChargingOnly) }
    var userPaused by remember { mutableStateOf(Store.stUserPaused) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { st = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { if (SyncEngine.running) SyncEngine.state() else null }; kotlinx.coroutines.delay(2000) }
    }
    val s = st
    StepRow(1, if (SyncEngine.running) "Syncthing läuft" else "Syncthing startet …", done = SyncEngine.running && s != null)
    val link = SyncActivity.link()
    val pcDev = Store.pairedDevices.firstOrNull { Devices.isOnline(it.id) }
    StepRow(2, when (link) {
        SyncActivity.Link.CONNECTED, SyncActivity.Link.READY -> "Mit dem PC eingerichtet"
        SyncActivity.Link.NOT_PAIRED -> "Noch nicht mit dem PC gekoppelt"
        SyncActivity.Link.PC_OFFLINE -> "PC nicht erreichbar"
        SyncActivity.Link.NEED_SETUP -> "Noch nicht mit dem PC eingerichtet"
    }, done = link == SyncActivity.Link.CONNECTED || link == SyncActivity.Link.READY) {
        when (link) {
            SyncActivity.Link.NOT_PAIRED -> TextButton(onClick = onPair) { Text("Koppeln", color = ORANGE) }
            SyncActivity.Link.PC_OFFLINE -> TextButton(onClick = onPair) { Text("Meine Geräte", color = ORANGE) }
            else -> TextButton(enabled = pcDev != null && !busy && SyncEngine.running, onClick = {
                busy = true; note = "Richte ein …"
                // Läuft die Automatik nicht, Syncthing für das Einrichten kurz wecken
                SyncEngine.manual = true; SyncEngine.recheck(ctx)
                scope.launch {
                    note = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DeviceSync.askPcSyncthing(pcDev!!) }
                    busy = false
                    kotlinx.coroutines.delay(90_000); SyncEngine.manual = false; SyncEngine.recheck(ctx)
                }
            }) { Text(if (link == SyncActivity.Link.NEED_SETUP) "Einrichten" else "Neu einrichten", color = ORANGE) }
        }
    }
    // Zustand der Verbindung (kein Schritt zum Abhaken): sie besteht nur, solange synchronisiert wird
    if (link == SyncActivity.Link.CONNECTED || link == SyncActivity.Link.READY) Text(
        when {
            s?.connected == true -> "Verbindung: aktiv"
            SyncEngine.pauseReason != null -> "Verbindung: ruht – " + SyncEngine.pauseReason!!.substringBefore(" –").replaceFirstChar { it.lowercase() }
            else -> "Verbindung: wartet auf den PC"
        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 46.dp))
    note?.let { Text(it, color = ORANGE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 46.dp)) }
    // Fortschritt
    if (s != null && s.folderPath != null) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val txt = when {
            SyncEngine.pauseReason != null -> SyncEngine.pauseReason!!
            !s.connected && link == SyncActivity.Link.NEED_SETUP -> "Noch nicht eingerichtet"
            !s.connected -> "Wartet auf den PC" + (SyncActivity.lastOk?.let { " · zuletzt abgeglichen $it" } ?: "")
            s.needBytes > 0 -> "Überträgt … ${s.percent} % · ${"%.1f".format(s.needBytes / 1e9)} GB offen"
            s.folderState == "scanning" -> "Prüft den Ordner …"
            else -> "Alles gleich ✓"
        }
        Text(txt, style = MaterialTheme.typography.bodyMedium)
        if (s.connected && s.needBytes > 0) androidx.compose.material3.LinearProgressIndicator(progress = { s.percent / 100f }, color = ORANGE, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
    // Falls etwas nicht startet: die letzten Zeilen von Syncthing (für Screenshots)
    var showLog by remember { mutableStateOf(false) }
    Row(Modifier.padding(start = 36.dp)) {
        TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Protokoll ausblenden" else "Protokoll") }
        TextButton(onClick = { Thread { val n = ProtocolExport.save(ctx); android.os.Handler(android.os.Looper.getMainLooper()).post { note = n } }.start() }) { Text("Herunterladen", color = ORANGE) }
    }
    if (showLog) Text(SyncEngine.lastLog().filterNot { it.contains("lookup ") || it.contains("elay") || it.contains("[::1]:53") }.takeLast(15).joinToString("\n").ifEmpty { "(noch nichts)" }, style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    // Wann übertragen wird
    SettingRow(Icons.Filled.Wifi, "Nur im WLAN", onClick = { wifi = !wifi; Store.setStWifiOnly(ctx, wifi); SyncEngine.recheck(ctx) }) {
        androidx.compose.material3.Switch(wifi, { wifi = it; Store.setStWifiOnly(ctx, it); SyncEngine.recheck(ctx) })
    }
    SettingRow(Icons.Filled.BatteryChargingFull, "Nur beim Laden", onClick = { charge = !charge; Store.setStChargingOnly(ctx, charge); SyncEngine.recheck(ctx) }) {
        androidx.compose.material3.Switch(charge, { charge = it; Store.setStChargingOnly(ctx, it); SyncEngine.recheck(ctx) })
    }
    SettingRow(Icons.Filled.Pause, "Pausieren", onClick = { userPaused = !userPaused; Store.setStUserPaused(ctx, userPaused); SyncEngine.recheck(ctx) }) {
        androidx.compose.material3.Switch(userPaused, { userPaused = it; Store.setStUserPaused(ctx, it); SyncEngine.recheck(ctx) })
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
        else Text(if (n == 0) "•" else "$n", Modifier.size(22.dp), textAlign = TextAlign.Center, color = ORANGE, fontWeight = FontWeight.Bold)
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

/** Verlauf zum Ausklappen: was Syncthing und die App zuletzt gemacht haben (damit man sieht, warum etwas „arbeitet“). */
@Composable
private fun SyncLog() {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text("Verlauf", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(SyncActivity.log.firstOrNull()?.text ?: "noch nichts", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(2f).padding(horizontal = 8.dp))
            Text(if (open) "▲" else "▼")
            InfoButton("Verlauf", "Zeigt, was Syncthing und die App in letzter Zeit gemacht haben – z. B. „Ordner: prüft den Ordner nach Änderungen“, „PC nicht (mehr) erreichbar“ oder „Bibliothek: 12 neue Lieder“. Hilft zu verstehen, warum der Abgleich arbeitet.")
        }
        if (open) {
            val f = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.GERMANY)
            if (SyncActivity.log.isEmpty()) Text("Noch nichts passiert, seit die App offen ist.", style = MaterialTheme.typography.bodySmall)
            for (e in SyncActivity.log.take(40)) Text(f.format(java.util.Date(e.time)) + "  " + e.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}
