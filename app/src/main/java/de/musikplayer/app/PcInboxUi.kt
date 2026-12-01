package de.musikplayer.app

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val ACT_LABEL = mapOf("REPLACE" to "Neue behalten, alte ersetzen", "BOTH" to "Beide behalten", "DISCARD" to "Neue verwerfen")
private val GROUPS = listOf("Neue besser", "Vorhandene besser", "Gleichwertig", "Identisch", "Andere Version", "Name vergeben")

private fun len(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/**
 * Eingang am PC prüfen – vom Handy aus, gleiche Empfehlung wie am PC: Filter, nach Interpret, Probehören (Datei kommt vom PC),
 * eine oder alle auf einmal. Ausgeführt wird am PC; das Ergebnis kommt per Syncthing aufs Handy. Die PC-App muss dafür offen sein.
 */
@Composable
fun PcInboxPage(vm: MusicViewModel, onBack: () -> Unit) {
    BackHandler { onBack() }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf<String?>(null) }
    var byArtist by remember { mutableStateOf(true) }
    var confirm by remember { mutableStateOf<List<SyncActivity.InboxItem>?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    var pausedApp by remember { mutableStateOf(false) }
    fun stop() {
        player[0]?.let { try { it.stop() } catch (e: Exception) { }; it.release() }
        player[0] = null; playing = null
        if (pausedApp) { pausedApp = false; if (!vm.isPlaying) vm.togglePlay() }
    }
    fun preview(key: String, which: String, startMs: Long) {
        val id = "$key|$which"
        if (playing == id) { stop(); return }
        stop()
        val (url, headers) = SyncActivity.fileUrl(key, which) ?: return
        if (vm.isPlaying) { vm.togglePlay(); pausedApp = true }
        val mp = MediaPlayer()
        player[0] = mp; playing = id
        try {
            mp.setDataSource(ctx, Uri.parse(url), headers)
            mp.setOnPreparedListener { it.seekTo(startMs.toInt()); it.start() }
            mp.setOnCompletionListener { if (playing == id) stop() }
            mp.setOnErrorListener { _, _, _ -> if (playing == id) stop(); true }
            mp.prepareAsync()
        } catch (e: Exception) { stop() }
    }
    DisposableEffect(Unit) { onDispose { stop() } }
    LaunchedEffect(Unit) { SyncActivity.refreshInbox() }

    val all = SyncActivity.inbox
    Column(Modifier.fillMaxSize()) {
        PageHeader(
            "Eingang am PC", onBack,
            info = "Neue Musik, die am PC im Ordner „Eingang“ liegt und die es schon gibt. Alles andere ist schon übernommen und kommt per Syncthing.\n\n" +
                "Die Empfehlung vergleicht Länge (andere Länge = andere Fassung, beide behalten), Qualität (kbit/s, verlustfrei zählt am meisten) und Angaben " +
                "(Titel, Interpret, Album, Cover). ▶ spielt die Datei vom PC zum Reinhören.\n\nAusgeführt wird am PC – die PC-App muss offen sein."
        )
        if (all == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("PC nicht erreichbar – PC-App öffnen", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Column
        }
        if (SyncActivity.pcBusy) Text(SyncActivity.pcInfo.ifBlank { "PC arbeitet …" }, Modifier.padding(horizontal = 16.dp), color = ORANGE, style = MaterialTheme.typography.bodySmall)
        if (all.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nichts zu entscheiden", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            return@Column
        }
        val shown = all.filter { filter == null || it.group == filter }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, { Text("Alle · ${all.size}") })
            for (g in GROUPS) { val n = all.count { it.group == g }; if (n > 0) FilterChip(filter == g, { filter = if (filter == g) null else g }, { Text("$g · $n") }) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${shown.size} Lieder", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("Nach Interpret ", style = MaterialTheme.typography.labelMedium)
            Switch(byArtist, { byArtist = it })
        }
        Button(
            onClick = { confirm = shown }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black), enabled = shown.isNotEmpty()
        ) { Text("Empfehlung für alle ${shown.size} übernehmen") }
        val groups = if (!byArtist) listOf("" to shown) else shown.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() }
        ScrollColumn(Modifier.fillMaxSize()) {
            for ((artist, list) in groups) {
                if (byArtist) item(key = "h:$artist") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(artist, style = MaterialTheme.typography.titleMedium, color = ORANGE, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { confirm = list }) { Text("Alle ${list.size}", color = ORANGE) }
                    }
                }
                items(list, key = { it.key }) { it ->
                    PcInboxCard(it, playing, onPreview = { which, start -> preview(it.key, which, start) }) { act ->
                        scope.launch { if (playing?.startsWith(it.key) == true) stop(); SyncActivity.decide(listOf(it.key), act?.let { a -> mapOf(it.key to a) }) }
                    }
                }
            }
        }
    }
    confirm?.let { list ->
        val counts = list.groupingBy { it.act }.eachCount()
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Empfehlung für ${list.size} Lieder übernehmen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((a, l) in ACT_LABEL) counts[a]?.let { n -> Text("$n × $l") }
                    val unsure = list.count { !it.sure }
                    if (unsure > 0) Text("⚠ $unsure davon sind nicht ganz eindeutig – vorher reinhören lohnt sich.", color = ORANGE, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { val l = list; confirm = null; stop(); scope.launch { SyncActivity.decide(l.map { it.key }) } }) { Text("Übernehmen", color = ORANGE) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } }
        )
    }
}

@Composable
private fun PcInboxCard(it: SyncActivity.InboxItem, playing: String?, onPreview: (String, Long) -> Unit, onAct: (String?) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(10.dp)
    ) {
        Text(it.new.title.ifBlank { it.new.name }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(it.how, style = MaterialTheme.typography.labelMedium, color = if (it.how == "Klingt sehr ähnlich") ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        val max = maxOf(it.new.kbps, it.old?.kbps ?: 0, 320)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PcSide(it, "new", "Neu", it.new, it.act == "REPLACE" || it.act == "BOTH", max, playing, onPreview, Modifier.weight(1f))
            val o = it.old
            if (o != null) PcSide(it, "old", "Vorhanden", o, it.act == "DISCARD" || it.act == "BOTH", max, playing, onPreview, Modifier.weight(1f))
        }
        Text((if (it.sure) "★ " else "⚠ ") + it.reason, Modifier.padding(top = 6.dp), color = if (it.sure) ORANGE else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Button(onClick = { onAct(null) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
            Text("Empfehlung: ${ACT_LABEL[it.act] ?: it.act}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((a, l) in ACT_LABEL) if (a != it.act && (it.old != null || a != "REPLACE")) OutlinedButton(onClick = { onAct(a) }, modifier = Modifier.weight(1f)) {
                Text(if (it.old == null && a == "BOTH") "Übernehmen" else l, maxLines = 2, style = MaterialTheme.typography.labelSmall,
                    color = if (a == "DISCARD") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun PcSide(item: SyncActivity.InboxItem, which: String, label: String, s: SyncActivity.Side, best: Boolean, maxKbps: Int,
                   playing: String?, onPreview: (String, Long) -> Unit, modifier: Modifier) {
    val on = playing == "${item.key}|$which"
    Column(modifier.clip(RoundedCornerShape(10.dp)).border(if (best) 2.dp else 1.dp, if (best) ORANGE else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(if (on) ORANGE else MaterialTheme.colorScheme.surfaceVariant).clickable { onPreview(which, s.durationMs / 3) },
                contentAlignment = Alignment.Center) {
                Icon(if (on) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (on) "Stopp" else "Reinhören", tint = if (on) Color.Black else MaterialTheme.colorScheme.onSurface)
            }
            Column(Modifier.padding(start = 8.dp).weight(1f)) {
                Text(label + if (best) " ★" else "", style = MaterialTheme.typography.labelLarge, color = if (best) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(s.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(if (s.lossless) "verlustfrei · ${s.ext.uppercase()}" else "${s.kbps} kbit/s · ${s.ext.uppercase()}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        LinearProgressIndicator(progress = { if (s.lossless) 1f else (s.kbps.toFloat() / maxKbps).coerceIn(0.03f, 1f) },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), color = ORANGE)
        Text("${len(s.durationMs)} · ${"%.1f".format(s.size / 1048576.0)} MB", style = MaterialTheme.typography.bodySmall)
        Text(listOf("Titel" to s.title.isNotBlank(), "Interpret" to s.artist.isNotBlank(), "Album" to s.album.isNotBlank(), "Cover" to s.cover)
            .joinToString(" ") { (n, ok) -> (if (ok) "✓" else "✗") + n }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Oben unter Optionen › Abgleich & Sync: was gerade läuft, „Jetzt abgleichen“, Eingang am PC. */
@Composable
fun SyncActivityCard(onOpenInbox: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val st = SyncActivity.st
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Aktivität", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        Store.syncMode != 1 -> "Abgleich startest du unter Meine Geräte"
                        st == null -> "Syncthing startet …"
                        !st.connected -> "PC nicht verbunden"
                        st.folderState == "scanning" -> "Prüft den Ordner auf Änderungen …"
                        st.percent >= 100 -> "Alles abgeglichen ✓"
                        else -> "Überträgt … ${st.percent} % · ${"%.0f".format(st.needBytes / 1048576.0)} MB offen"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(enabled = !busy && SyncActivity.step == null, onClick = { busy = true; scope.launch { SyncActivity.syncNow(); busy = false } }) {
                Text(if (busy || SyncActivity.step != null) "Läuft …" else "Jetzt abgleichen", color = ORANGE)
            }
        }
        if (st != null && st.connected && st.percent < 100) LinearProgressIndicator(progress = { st.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
        // was gerade passiert bzw. das Ergebnis
        SyncActivity.step?.let { step ->
            Text(step, style = MaterialTheme.typography.bodySmall, color = ORANGE)
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE)
        }
        if (SyncActivity.step == null) SyncActivity.result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFF66BB6A)) }
        val n = SyncActivity.pending
        if (n > 0) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpenInbox() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Eingang am PC · $n warten auf deine Entscheidung", Modifier.weight(1f), color = ORANGE, style = MaterialTheme.typography.bodyMedium)
            Text("Prüfen ›", color = ORANGE, style = MaterialTheme.typography.labelLarge)
        }
    }
}
