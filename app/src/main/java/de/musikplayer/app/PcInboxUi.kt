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
import androidx.compose.material.icons.filled.Speed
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
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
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
        PcDetail("Titel", s.title)
        PcDetail("Interpret", s.artist)
        PcDetail("Album", s.album)
        PcDetail("Genre", s.genre)
        PcDetail("Cover", if (s.cover) "✓" else "")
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
                        SyncEngine.pauseReason != null -> "Ruht · " + SyncEngine.pauseReason!!.substringBefore(" –").replaceFirstChar { it.lowercase() }
                        !st.connected -> "Wartet auf den PC" + (SyncActivity.lastOk?.let { " · zuletzt abgeglichen $it" } ?: "")
                        st.folderState == "scanning" -> "Prüft den Ordner auf Änderungen …"
                        st.percent >= 100 -> "Alles abgeglichen ✓"
                        else -> "Überträgt … ${st.percent} % · ${"%.0f".format(st.needBytes / 1048576.0)} MB offen"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(enabled = !busy && SyncActivity.step == null && SyncActivity.syncBlock() == null, onClick = { busy = true; scope.launch { SyncActivity.syncNow(); busy = false } }) {
                Text(if (busy || SyncActivity.step != null) "Läuft …" else "Jetzt synchronisieren", color = ORANGE)
            }
        }
        if (st != null && st.connected && st.percent < 100) LinearProgressIndicator(progress = { st.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
        SyncActivity.syncBlock()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        // was gerade passiert bzw. das Ergebnis
        SyncActivity.step?.let { step ->
            val stopCtx = LocalContext.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = ORANGE)
                // sanft beenden: laufende Dateien noch fertig, dann einlesen und ruhen
                if (!SyncActivity.stopping && !SyncActivity.stopRequested) TextButton(onClick = { SyncActivity.requestStop(stopCtx) }) { Text("Stoppen") }
            }
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE)
        }
        if (SyncActivity.step == null) SyncActivity.result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFF66BB6A)) }
        // Ausklappen: was passiert gerade genau?
        var details by remember { mutableStateOf(false) }
        Text(
            (if (details) "▾ " else "▸ ") + "Was passiert gerade?", Modifier.fillMaxWidth().clickable { details = !details }.padding(vertical = 2.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (details) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val small = MaterialTheme.typography.bodySmall
            Text("Verbindung zum PC: " + if (st == null) "Syncthing startet …" else SyncActivity.linkText(), style = small)
            if (st != null) Text("Syncthing: " + when {
                st.folderState == "scanning" -> "prüft den Ordner auf Änderungen"
                st.folderState.startsWith("sync") && st.connected -> "gleicht ab"
                st.folderState.startsWith("sync") -> "wartet auf den PC"
                else -> "ruht"
            } + (if (st.needBytes > 0) " · ${"%.1f".format(st.needBytes / 1e6)} MB offen" else ""), style = small)
            Text("Klang-IDs: " + if (SoundPrints.running) "noch ${SoundPrints.remaining} von ${SoundPrints.batchTotal}" else "nichts zu tun", style = small)
            Text("Eingang am PC: " + if (SyncActivity.inbox == null) "PC nicht erreichbar" else "${SyncActivity.pending} warten", style = small)
            Text("Schnell-Sync: " + if (Store.fastSync) "an" else "aus", style = small)
            Text("Zuletzt vollständig abgeglichen: " + (SyncActivity.lastOk ?: "noch nicht in dieser Sitzung"), style = small)
        }
        val n = SyncActivity.pending
        if (n > 0) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpenInbox() }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Eingang am PC · $n warten auf deine Entscheidung", Modifier.weight(1f), color = ORANGE, style = MaterialTheme.typography.bodyMedium)
            Text("Prüfen ›", color = ORANGE, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Eine Angabe zum Lied (Name klein, Wert daneben); fehlt sie, steht „fehlt“ in Rot. */
@Composable
private fun PcDetail(name: String, value: String) {
    Row(Modifier.padding(top = 1.dp)) {
        Text(name, Modifier.width(62.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isBlank()) Text("fehlt", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        else Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Frage vom PC: Schnell-Sync umschalten? Groß in der Mitte, damit man es nicht übersieht. */
@Composable
fun FastSyncAsk() {
    val on = SyncActivity.fastAsk ?: return
    val ctx = LocalContext.current.applicationContext
    AlertDialog(
        onDismissRequest = { },
        title = { Text(if (on) "Schnell-Sync einschalten?" else "Schnell-Sync ausschalten?") },
        text = {
            Text(
                if (on) "Der PC hat Schnell-Sync eingeschaltet. Neue Lieder kommen dann ohne vorherige Klang-ID rüber, die Klang-IDs werden später nachgeholt."
                else "Der PC hat Schnell-Sync ausgeschaltet. Neue Lieder bekommen ihre Klang-ID, bevor sie rüberkommen."
            )
        },
        confirmButton = { Button(onClick = { SyncActivity.answerFast(ctx, true) }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text(if (on) "Einschalten" else "Ausschalten") } },
        dismissButton = { TextButton(onClick = { SyncActivity.answerFast(ctx, false) }) { Text("Nein, so lassen") } }
    )
}

/** Zeile in Optionen › Abgleich & Sync: Schalter wie am PC; Rückmeldung vom PC darunter. */
@Composable
fun FastSyncRow() {
    val ctx = LocalContext.current.applicationContext
    var on by remember { mutableStateOf(Store.fastSync) }
    SettingRow(
        Icons.Filled.Speed, "Schnell-Sync", sub = if (Store.fastSyncUnsent) "Wird dem PC gemeldet …" else null,
        info = "Aus (Standard): Neue Lieder bekommen zuerst ihre Klang-ID und kommen dann rüber – die ID wandert vom PC mit, das Smartphone muss sie nicht nochmal berechnen.\n\n" +
            "An: Neue Lieder kommen sofort rüber, die Klang-IDs werden danach nachgeholt. Für den Sync sind sie nicht nötig.\n\n" +
            "Der Schalter gilt auf beiden Geräten: Eine Änderung wird dem anderen Gerät gemeldet und muss dort bestätigt werden.",
        onClick = { on = !on; SyncActivity.setFast(ctx, on) }
    ) { Switch(on, { on = it; SyncActivity.setFast(ctx, it) }) }
    SyncActivity.fastNote?.let { Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = ORANGE) }
}
