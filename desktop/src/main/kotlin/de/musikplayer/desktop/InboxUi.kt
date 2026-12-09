package de.musikplayer.desktop

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

// =====================================================================================
//  Eingang prüfen: Empfehlung mit Grund, Vergleich nebeneinander, Probehören, Filter, Gruppen, alle auf einmal.
// =====================================================================================

private fun len(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }
private fun mb(b: Long) = "%.1f MB".format(b / 1048576.0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InboxScreen() {
    var filter by remember { mutableStateOf<String?>(null) }
    var byArtist by remember { mutableStateOf(Prefs.ui("inbox.byArtist", 1) == 1) }
    var confirm by remember { mutableStateOf<List<Inbox.Item>?>(null) }
    val all = Inbox.pending
    val shown = remember(all, filter) { all.filter { filter == null || it.advice.group == filter } }

    Column(Modifier.fillMaxSize()) {
        // Kopf: Titel mit ⓘ, Eingang öffnen
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Eingang", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            InfoButton(
                "Eingang",
                "Neue Musik in den Ordner „_Eingang“ im Musikordner legen (der Unterstrich hält ihn ganz oben). Die App prüft jedes Lied per Klang-ID: Neues kommt sofort in die Bibliothek und geht ans Smartphone. " +
                    "Was es schon gibt, wartet hier – das hält den Rest nicht auf. Jedes neue Lied bekommt seine Klang-ID, bevor es ans Smartphone geht (außer im Schnell-Sync, siehe Optionen).\n\n" +
                    "Die Empfehlung vergleicht Länge (andere Länge = andere Fassung, beide behalten), Qualität (kbit/s, verlustfrei zählt am meisten) und Angaben (Titel, Interpret, Album, Cover).\n\n" +
                    "Ersetzen legt die neue Datei an den Platz der alten – Playlists und Höranzahl bleiben. Die alte kommt in den Windows-Papierkorb.\n\n" +
                    "Entscheidungen laufen im Hintergrund: das Lied verschwindet sofort aus der Liste, du kannst gleich weiterklicken. Vorher angehörte Dateien werden dafür freigegeben.\n\n" +
                    "Das geht auch am Smartphone (Optionen › Sync), solange die PC-App offen ist."
            )
            TextButton(onClick = { Inbox.openFolder() }) { Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp)); Text("  Eingang öffnen") }
        }
        Inbox.info?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = ORANGE, style = MaterialTheme.typography.bodySmall) }
        if (Inbox.lastMoved > 0) Text("✓ ${Inbox.lastMoved} neue Lieder sind schon in der Bibliothek und auf dem Weg zum Smartphone",
            Modifier.padding(horizontal = 20.dp, vertical = 2.dp), style = MaterialTheme.typography.bodySmall, color = Color(0xFF66BB6A))

        // Rückmeldung groß und eindeutig: läuft noch / fertig / etwas ging nicht
        val st = Inbox.status
        if (Inbox.working > 0 || st != null) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp))
                .background(if (Inbox.working > 0) MaterialTheme.colorScheme.surfaceVariant else if (Inbox.statusOk) Color(0xFF1B3A22) else Color(0xFF4A1F1F))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (Inbox.working > 0) {
                CircularProgressIndicator(Modifier.size(22.dp), color = ORANGE, strokeWidth = 2.dp)
                Text("   Wird erledigt … noch ${Inbox.working}", style = MaterialTheme.typography.titleMedium, color = ORANGE)
            } else Text(st.orEmpty(), style = MaterialTheme.typography.titleMedium, color = if (Inbox.statusOk) Color(0xFF81C784) else Color(0xFFEF9A9A))
        }

        if (all.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (Inbox.busy) "Wird geprüft …" else "Nichts zu entscheiden", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        // Filter wie am Handy: Chips mit Anzahl
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == null, { filter = null }, { Text("Alle · ${all.size}") })
            for (g in Inbox.GROUPS) {
                val n = all.count { it.advice.group == g }
                if (n > 0) FilterChip(filter == g, { filter = if (filter == g) null else g }, { Text("$g · $n") })
            }
        }
        // feste Leiste: Anzahl, Gruppieren, alle auf einmal
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${shown.size} Lieder", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("Nach Interpret  ", style = MaterialTheme.typography.labelLarge)
            Switch(byArtist, { byArtist = it; Prefs.setUi("inbox.byArtist", if (it) 1 else 0) })
            Spacer(Modifier.width(16.dp))
            Button(
                onClick = { confirm = shown }, enabled = shown.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)
            ) { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Text("  Empfehlung für alle ${shown.size}") }
        }
        val groups = remember(shown, byArtist) {
            if (!byArtist) listOf("" to shown) else shown.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() }
        }
        ScrollColumn(Modifier.fillMaxSize()) {
            for ((artist, list) in groups) {
                if (byArtist) item(key = "h:$artist") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(artist, style = MaterialTheme.typography.titleMedium, color = ORANGE, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${list.size}  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { confirm = list }) { Text("Empfehlung für alle ${list.size}", color = ORANGE) }
                    }
                }
                items(list, key = { it.key }) { InboxCard(it) }
            }
        }
    }

    confirm?.let { list ->
        val counts = list.groupingBy { it.advice.act }.eachCount()
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Empfehlung für ${list.size} Lieder übernehmen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (a in Inbox.Act.values()) counts[a]?.let { n -> Text("$n × ${a.label}") }
                    val unsure = list.count { !it.advice.sure }
                    if (unsure > 0) Text("⚠ $unsure davon sind nicht ganz eindeutig – vorher reinhören lohnt sich.", color = ORANGE, style = MaterialTheme.typography.bodySmall)
                    Text("Gelöschtes kommt in den Windows-Papierkorb.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { Inbox.decide(list); confirm = null }) { Text("Übernehmen", color = ORANGE) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Abbrechen") } }
        )
    }
}

/** Ein Lied: links neu, rechts vorhanden; empfohlene Seite orange umrandet; darunter Grund und Knöpfe. */
@Composable
private fun InboxCard(it: Inbox.Item) {
    val adv = it.advice
    val newWins = adv.act == Inbox.Act.REPLACE
    val oldWins = adv.act == Inbox.Act.DISCARD
    val both = adv.act == Inbox.Act.BOTH
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${it.new.title.ifBlank { it.new.file.nameWithoutExtension }}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(it.how, style = MaterialTheme.typography.labelMedium, color = if (it.how == "Klingt sehr ähnlich") ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        val max = maxOf(it.new.kbps, it.old?.kbps ?: 0, 320)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SideBox(it, "new", "Neu", it.new, newWins || both, max, Modifier.weight(1f))
            val o = it.old
            if (o != null) SideBox(it, "old", "Vorhanden", o, oldWins || both, max, Modifier.weight(1f))
            else Box(Modifier.weight(1f).height(120.dp), contentAlignment = Alignment.Center) {
                Text("Anderes Lied mit gleichem Dateinamen", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (adv.sure) "★ " else "⚠ ") + adv.reason, Modifier.weight(1f), color = if (adv.sure) ORANGE else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        it.failure?.let { f -> Text("⚠ Letzter Versuch: $f – nochmal drücken", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp)) }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { Inbox.decide(listOf(it)) }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) {
                Text("Empfehlung: ${adv.act.label}")
            }
            for (a in Inbox.Act.values()) if (a != adv.act && (it.old != null || a != Inbox.Act.REPLACE)) {
                OutlinedButton(onClick = { Inbox.decide(listOf(it), mapOf(it.key to a)) }) {
                    Text(if (it.old == null && a == Inbox.Act.BOTH) "Mit neuem Namen übernehmen" else a.label,
                        color = if (a == Inbox.Act.DISCARD) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Eine Seite: Cover, ▶ Probehören, Datei, Balken für Qualität, Länge, Größe, Angaben. */
@Composable
private fun SideBox(item: Inbox.Item, which: String, label: String, s: Inbox.Side, best: Boolean, maxKbps: Int, modifier: Modifier) {
    val id = "${item.key}|$which"
    val playing = Preview.playing == id
    Column(
        modifier.clip(RoundedCornerShape(10.dp)).border(if (best) 2.dp else 1.dp, if (best) ORANGE else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp)) {
                FileCover(s.file, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)))
                Box(
                    Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))
                        .clickable { Preview.toggleFile(id, s.file, s.durationMs) },
                    contentAlignment = Alignment.Center
                ) { Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stopp" else "Probehören", tint = Color.White) }
            }
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (best) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (best) Text("  ★ empfohlen", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                    if (playing) { Spacer(Modifier.width(8.dp)); Text("♪ läuft", style = MaterialTheme.typography.labelSmall, color = ORANGE) }
                }
                Text(s.file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.file.parentFile?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(6.dp))
        Metric("Qualität", if (s.lossless) "verlustfrei (${s.ext.uppercase()})" else "${s.kbps} kbit/s · ${s.ext.uppercase()}", if (s.lossless) 1f else s.kbps.toFloat() / maxKbps)
        Text("Länge ${len(s.durationMs)}   ·   ${mb(s.size)}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
        Detail("Titel", s.title)
        Detail("Interpret", s.artist)
        Detail("Album", s.album)
        Detail("Genre", s.genre)
        Detail("Cover", if (s.cover) "✓ vorhanden" else "")
    }
}

/** Eine Angabe zum Lied: Name links, Wert rechts; fehlt sie, steht „fehlt“ in Rot. */
@Composable
private fun Detail(name: String, value: String) {
    Row(Modifier.padding(vertical = 1.dp)) {
        Text(name, Modifier.width(70.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (value.isBlank()) Text("fehlt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Metric(name: String, value: String, frac: Float) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row { Text(name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)); Text(value, style = MaterialTheme.typography.bodySmall) }
        LinearProgressIndicator(progress = { frac.coerceIn(0.03f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = ORANGE)
    }
}

private val fileCovers = HashMap<String, ImageBitmap?>()

/** Bild einer Datei (eingebettet oder cover.jpg daneben). */
@Composable
fun FileCover(f: File, modifier: Modifier) {
    val img by produceState(fileCovers[f.path], f.path) {
        if (!fileCovers.containsKey(f.path)) value = withContext(Dispatchers.IO) { LocalCovers.loadFile(f, 128) }.also { fileCovers[f.path] = it }
    }
    Box(modifier.background(placeholderColor(f.name)), contentAlignment = Alignment.Center) {
        val b = img
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.8f))
    }
}

// ---------------------------------------------------------------- Sync unten links, Glocke oben rechts

/** Oben rechts neben der Glocke: „Sync“ gleicht sofort ab. Orange = Synchronisation möglich/läuft (dreht sich), grau = nichts zu tun. */
@Composable
fun SyncTopButton() {
    val working = Inbox.busy || Inbox.working > 0 || PcLibrary.scanning || Activity.step != null
    val rot by androidx.compose.animation.core.rememberInfiniteTransition().animateFloat(
        0f, -360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.LinearEasing))
    )
    IconButton(onClick = { Inbox.sync() }, enabled = PhoneLink.syncBlock() == null && PhoneLink.connected) {
        Icon(
            Icons.Filled.Sync, if (working) "Synchronisation läuft …" else "Synchronisation",
            Modifier.rotate(if (working) rot else 0f),
            tint = if (working || SyncAuto.available) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
    LaunchedEffect(Unit) { Inbox.startWatching() }
}

/** Was gerade läuft (für die Glocke): Syncthing, Eingang, Musikordner, Klang-IDs – mit Schritt und Ergebnis von „Jetzt abgleichen“. */
object Activity {
    var live by mutableStateOf<Syncthing.Live?>(null)
        private set
    private var wasBig = false
    /** Zuletzt vollständig mit dem Handy abgeglichen (Uhrzeit), null = in dieser Sitzung noch nicht. */
    var lastOk by mutableStateOf<Long?>(null)
        private set
    /** Schritt von „Jetzt abgleichen“ (null = nichts läuft) und das Ergebnis danach. */
    private var stepState by mutableStateOf<String?>(null)
    private var resultState by mutableStateOf<String?>(null)
    var step: String?
        get() = stepState
        set(v) { if (v != null && v != stepState) AppLog.i("Sync", v); stepState = v }
    var result: String?
        get() = resultState
        set(v) { if (v != null && v != resultState) AppLog.i("Sync", "Ergebnis: $v"); resultState = v }
    /** Ergebnis ist ein echter Fehler (rot) – sonst neutral. */
    var resultBad by mutableStateOf(false)
    /** Sync wird noch vorbereitet (Ordner prüfen) – das Handy wartet damit. */
    @Volatile var prep = false
    /** Klang-IDs, die das Handy gerade noch berechnet: (offen, gesamt). */
    var phoneKlang by mutableStateOf(0 to 0)
    /** Geteilte Aufgaben am Smartphone (Klang-IDs, Klangprofile, Genres) – für die gemeinsame Anzeige. */
    var phoneWork by mutableStateOf<org.json.JSONObject?>(null)
        private set
    private var polling = false
    /** Größter offener Stand seit dem letzten „alles gleich“ – für „noch 12 von 40 Dateien“. */
    private var peakTo by mutableStateOf(0)
    private var peakFrom by mutableStateOf(0)

    /** „PC → Handy: noch 12 von 40 Dateien · Handy → PC: noch 3 von 5“ (null = nichts offen). */
    fun progress(): String? {
        val l = live ?: return null
        if (!l.connected) return null
        val parts = ArrayList<String>()
        if (l.phoneNeedItems > 0) parts += "PC → Smartphone: noch ${l.phoneNeedItems} von ${maxOf(peakTo, l.phoneNeedItems)} Dateien" + (if (l.phoneNeedBytes > 0) " (${"%.0f".format(l.phoneNeedBytes / 1048576.0)} MB)" else "")
        if (l.needItems > 0) parts += "Smartphone → PC: noch ${l.needItems} von ${maxOf(peakFrom, l.needItems)} Dateien"
        return if (parts.isEmpty()) null else parts.joinToString("  ·  ")
    }

    suspend fun poll() {
        if (polling) return
        polling = true
        while (true) {
            val l = if (Prefs.syncMode == 1) withContext(Dispatchers.IO) { Syncthing.live(PcLibrary.dir?.path) } else null
            live = l
            if (l != null) {
                if (l.phoneNeedItems == 0 && peakTo > 0) TransferLog.add("Dateien ans Smartphone", peakTo)
                if (l.needItems == 0 && peakFrom > 0) TransferLog.add("Dateien vom Smartphone", peakFrom)
                peakTo = if (l.phoneNeedItems == 0) 0 else maxOf(peakTo, l.phoneNeedItems)
                peakFrom = if (l.needItems == 0) 0 else maxOf(peakFrom, l.needItems)
            }
            if (l != null && l.connected && l.percent >= 100 && l.state == "idle") lastOk = System.currentTimeMillis()
            // Großer Sync vorbei: zuerst übernehmen, was das Smartphone schon hat (Messwerte, Prüfungen, Klang-IDs), dann weiterrechnen
            val big = PcTasks.syncPause
            if (wasBig && !big) {
                AppLog.i("Sync", "Sync fertig – übernehme Ergebnisse vom Smartphone, dann gehen die Hintergrundaufgaben weiter")
                withContext(Dispatchers.IO) {
                    try { PcShared.reload() } catch (e: Exception) { }
                    try { PcMeasShare.forget(); PcMeasShare.sync() } catch (e: Exception) { }
                    try { PcIdentityCheck.forget(); PcIdentityCheck.syncShared(force = true) } catch (e: Exception) { }
                }
                try { PcSoundPrints.start(); PcSoundFeels.start() } catch (e: Exception) { }
            }
            wasBig = big
            // Klang-IDs am Handy (läuft dort im Hintergrund, z. B. nach neuen Liedern vom PC)
            val st = if (PhoneLink.connected) withContext(Dispatchers.IO) { PhoneLink.syncStatus() } else null
            phoneKlang = st?.let { it.optInt("spRemaining") to it.optInt("spTotal") } ?: (0 to 0)
            phoneWork = st?.optJSONObject("work")
            delay(if (working) 1500 else 4000)
        }
    }
    val syncthingBusy: Boolean get() = live?.let { (it.connected && it.percent < 100) || it.state == "scanning" || it.state == "syncing" || it.state.startsWith("sync-") } == true
    val transferring: Boolean get() = syncthingBusy
    val working: Boolean get() = syncthingBusy || phoneKlang.first > 0 || Inbox.busy || Inbox.working > 0 || PcLibrary.scanning || PcSoundPrints.running || PcGenres.running || PcAdjust.running || step != null

    fun clock(t: Long): String = java.text.SimpleDateFormat("HH:mm").format(java.util.Date(t))
}

/** Glocke oben rechts: Zahl = offene Entscheidungen, dreht sich, solange etwas läuft; Klick zeigt was. */
@Composable
fun ActivityBell() {
    var open by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    if (showLog) AlertDialog(
        onDismissRequest = { showLog = false },
        title = { Text("Verlauf") },
        text = {
            val all = TransferLog.all()
            ScrollColumn(Modifier.width(520.dp).heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(all.size) { i -> Text(TransferLog.line(all[i]), style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = { showLog = false }) { Text("Schließen") } }
    )
    LaunchedEffect(Unit) { Activity.poll() }
    // Roter Punkt blinkt nur bei echter Arbeit mit dem Smartphone (Synchronisation, Übertragung, Eingang);
    // eigene Hintergrundarbeit (Einlesen, Klang-IDs, Genres, Anpassungen) zeigt nur ein kleines Drehsymbol
    val busy = PhoneLink.connected && (Activity.step != null || Activity.syncthingBusy || Activity.phoneKlang.first > 0 || Inbox.busy)
    val background = (PcTasks.running && !PcTasks.paused) || PcLibrary.scanning || Inbox.working > 0
    // eindeutig doppelte Lieder bleiben als Punkt an der Glocke, bis sie aufgeräumt oder als „Passt so“ markiert sind
    val dot = busy || SyncAuto.available || PcDupes.exactCount() > 0
    val blink by androidx.compose.animation.core.rememberInfiniteTransition().animateFloat(
        1f, 0.15f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(650), androidx.compose.animation.core.RepeatMode.Reverse)
    )
    Box {
        BadgedBox(
            badge = { if (Inbox.pending.isNotEmpty()) Badge(containerColor = ORANGE, contentColor = Color.Black) { Text("${Inbox.pending.size}", maxLines = 1, softWrap = false) } },
            modifier = Modifier.padding(top = 6.dp, end = 10.dp)
        ) {
            IconButton(onClick = { open = true }) {
                Box {
                    Icon(Icons.Filled.Notifications, "Benachrichtigungen", tint = if (Inbox.pending.isNotEmpty()) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    // roter Punkt: blinkt bei Arbeit mit dem Smartphone, fest bei „Synchronisation verfügbar“; sonst ggf. kleines Drehsymbol
                    if (dot) Box(Modifier.align(Alignment.TopEnd).size(9.dp).clip(CircleShape).background(Color(0xFFE53935).copy(alpha = if (busy) blink else 1f)))
                    else if (background) CircularProgressIndicator(Modifier.align(Alignment.BottomEnd).size(9.dp), strokeWidth = 1.5.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        DropdownMenu(open, { open = false }) {
            Column(Modifier.width(400.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Aktivität", style = MaterialTheme.typography.titleMedium)
                // Auf einen Blick: Geräteverbindung und Synchronisation (farbig), Protokoll darunter
                StatusCard(
                    if (PhoneLink.connected) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                    if (PhoneLink.connected) "Verbunden · ${PhoneLink.phoneName ?: "Smartphone"}" else "Nicht verbunden", null
                )
                // Synchronisation ist eine eigene Aussage und gibt es nur mit Verbindung
                if (PhoneLink.connected && !(SyncAuto.available && Activity.step == null)) {
                    val blocked = PhoneLink.syncBlock()
                    StatusCard(if (blocked == null) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                        if (blocked == null) "Synchronisation bereit" else "Synchronisation gesperrt", blocked)
                }
                if (SyncAuto.available && Activity.step == null) StatusCard(
                    ORANGE, "Synchronisation verfügbar",
                    "Neues auf " + (if (SyncAuto.availOwn && SyncAuto.availPeer) "PC und Smartphone" else if (SyncAuto.availOwn) "dem PC" else "dem Smartphone")
                )
                // „Jetzt abgleichen“: Schritt bzw. Ergebnis
                Activity.step?.let {
                    ActivityRow("Jetzt synchronisieren", it, -1f)
                    // sanft beenden: laufende Dateien noch fertig, dann einlesen und ruhen
                    if (SyncAuto.manual && !SyncAuto.stopping) TextButton(onClick = { SyncAuto.requestStop() }) { Text("Stoppen") }
                }
                if (Activity.step == null) Activity.result?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = if (Activity.resultBad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
                // Abgleich mit dem Handy – nur „abgeglichen“, wenn das auch gerade stimmt
                val l = Activity.live
                if (Prefs.syncMode == 1) ActivityRow(
                    "Dateiabgleich",
                    when {
                        l == null -> "Syncthing startet …"
                        l.state == "scanning" -> "Prüft den Musikordner auf Änderungen …"
                        // Zwei verschiedene Verbindungen: Geräteverbindung (grüner Punkt) und Dateiabgleich (Syncthing). Nicht vermischen.
                        !l.connected && PhoneLink.connected -> "Ruht – startet mit „Jetzt synchronisieren“" + (Activity.lastOk?.let { " · zuletzt ${Activity.clock(it)}" } ?: "")
                        !l.connected -> "Smartphone nicht verbunden" + (Activity.lastOk?.let { " · zuletzt abgeglichen ${Activity.clock(it)}" } ?: "")
                        l.percent < 100 -> "Überträgt ans Smartphone … ${l.percent} % · noch ${l.phoneNeedItems} Dateien, ${mb(l.phoneNeedBytes)}"
                        l.needItems > 0 || l.state.startsWith("sync") -> "Holt ${l.needItems} Dateien vom Smartphone …"
                        else -> "Alles abgeglichen ✓" + (Activity.lastOk?.let { " · ${Activity.clock(it)}" } ?: "")
                    },
                    if (l != null && l.connected && l.percent < 100) l.percent / 100f else if (l?.state == "scanning" || l?.state?.startsWith("sync") == true) -1f else null
                )
                BackgroundTasks()
                PcDupes.exactCount().takeIf { it > 0 }?.let { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (n == 1) "1 Lied ist doppelt" else "$n Lieder sind doppelt", style = MaterialTheme.typography.labelLarge)
                            Text("gleicher Klang", style = MaterialTheme.typography.bodySmall, color = ORANGE)
                        }
                        TextButton(onClick = { open = false; Nav.dupesRequest = true; Nav.page = Page.Settings; Nav.playerOpen = false }) { Text("Ansehen", color = ORANGE) }
                    }
                }
                if (Inbox.busy) ActivityRow("Eingang", Inbox.info ?: "wird geprüft …", -1f)
                if (Inbox.working > 0) ActivityRow("Eingang", "Entscheidungen werden erledigt … noch ${Inbox.working}", -1f)
                if (Inbox.pending.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Eingang", style = MaterialTheme.typography.labelLarge)
                        Text("${Inbox.pending.size} Lieder warten auf deine Entscheidung", style = MaterialTheme.typography.bodySmall, color = ORANGE)
                    }
                    TextButton(onClick = { open = false; Nav.page = Page.Inbox; Nav.playerOpen = false }) { Text("Prüfen", color = ORANGE) }
                }
                val log = TransferLog.all()
                if (log.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Zuletzt", style = MaterialTheme.typography.labelLarge)
                    for (e in log.take(3)) Text(TransferLog.line(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Verlauf", Modifier.clickable { showLog = true }.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = ORANGE,
                        textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                }
                // läuft es auch am PC, steht der gemeinsame Stand schon oben bei den Hintergrundaufgaben
                Activity.phoneKlang.let { (r, t) -> if (r > 0 && !PcSoundPrints.running) ActivityRow("Klang-IDs am Smartphone", "noch $r von $t", if (t > 0) (t - r).toFloat() / t else -1f) }
                if (SyncAuto.available && Activity.step == null) TextButton(onClick = { SyncAuto.dismiss() }) { Text("Hinweis ausblenden") }
                HorizontalDivider()
                TextButton(onClick = { Inbox.sync() }, enabled = Activity.step == null && PhoneLink.syncBlock() == null) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(18.dp)); Text(if (Activity.step != null) "  Läuft …" else "  Jetzt synchronisieren")
                }
            }
        }
    }
}

/**
 * Hintergrundaufgaben am PC (Glocke und Optionen › Klang & Suche): Einlesen, Klang-IDs, Genres, Schlagwörter, Stille & Lautstärke –
 * mit Fortschritt und gemeinsamer Pause. Nichts los: nichts gezeigt (außer [always]).
 */
@Composable
fun BackgroundTasks(always: Boolean = false) {
    val any = PcTasks.running || PcLibrary.scanning
    if (!any && !always && PcGenres.result == null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Hintergrundaufgaben", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                color = if (PcTasks.paused) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE)
            if (PcTasks.running) TextButton(onClick = { PcTasks.toggle() }) {
                Icon(if (PcTasks.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null, Modifier.size(18.dp))
                Text(if (PcTasks.paused) " Fortsetzen" else " Pause")
            }
        }
        if (!any && always) Text("Gerade nichts zu tun", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val p = if (PcTasks.paused) " · angehalten" else if (PcTasks.syncPause) " · ruht, solange synchronisiert wird" else ""
        if (PcLibrary.scanning) ActivityRow("Musikordner", PcLibrary.scanInfo ?: "wird eingelesen …", -1f)
        val pw = Activity.phoneWork
        if (PcSoundPrints.running) TeamRow("Klang-IDs", (PcSoundPrints.batchTotal - PcSoundPrints.batchDone).coerceAtLeast(0), PcSoundPrints.batchTotal,
            PcSoundPrints.computedRun, PcSoundPrints.adoptedRun, PcTasks.Work.of(pw?.optJSONObject("sp")), p)
        if (PcSoundFeels.running && PcSoundFeels.batchTotal > 0) TeamRow("Klangprofile (Vorschläge)", (PcSoundFeels.batchTotal - PcSoundFeels.batchDone).coerceAtLeast(0),
            PcSoundFeels.batchTotal, PcSoundFeels.computedRun, PcSoundFeels.adoptedRun, PcTasks.Work.of(pw?.optJSONObject("sf")), p)
        if (PcGenres.running) ActivityRow("Genres", "noch ${(PcGenres.batchTotal - PcGenres.batchDone).coerceAtLeast(0)} von ${PcGenres.batchTotal}$p\n" +
                "Datei ${PcGenres.fromFile} · Netz ${PcGenres.fromWeb} · vom Smartphone ${PcGenres.fromPhone} · nichts gefunden ${PcGenres.nothing} · ohne Antwort ${PcGenres.noAnswer}" +
                (if (PcGenres.netDown) "\nInternetsuche ausgesetzt – Server antwortet nicht (Details im Protokoll)" else "") +
                (PcTasks.Work.of(pw?.optJSONObject("gn"))?.takeIf { it.run && PhoneLink.connected }?.let {
                    "\nDas Smartphone wartet, solange der PC sucht (MusicBrainz: 1 Anfrage je Sekunde pro Internetanschluss) – Ergebnisse werden getauscht"
                } ?: ""),
            if (PcGenres.batchTotal > 0) PcGenres.batchDone.toFloat() / PcGenres.batchTotal else -1f)
        else PcGenres.result?.let { r -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Genres", style = MaterialTheme.typography.labelLarge); Text(r, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextButton(onClick = { PcGenres.result = null }) { Text("Ausblenden") }
        } }
        if (PcTags.running) ActivityRow("Schlagwörter", (PcTags.info ?: "läuft …") + p, -1f)
        if (PcIdentityCheck.running) TeamRow("Interpret prüfen (MusicBrainz)", (PcIdentityCheck.total - PcIdentityCheck.done).coerceAtLeast(0), PcIdentityCheck.total,
            PcIdentityCheck.computedRun, PcIdentityCheck.adoptedRun, PcTasks.Work.of(pw?.optJSONObject("id")), p + (PcIdentityCheck.info?.takeIf { it.startsWith("Pausiert") }?.let { " · $it" } ?: ""))
        if (PcAdjust.running) ActivityRow("Stille & Lautstärke", "noch ${(PcAdjust.batchTotal - PcAdjust.batchDone).coerceAtLeast(0)} von ${PcAdjust.batchTotal} messen$p",
            if (PcAdjust.batchTotal > 0) PcAdjust.batchDone.toFloat() / PcAdjust.batchTotal else -1f)
    }
}

/**
 * Aufgabe, die PC und Smartphone sich teilen: Läuft sie auf beiden, zeigt die Zeile den gemeinsamen Stand
 * (PC von vorn, Smartphone von hinten – was eines fertig hat, überspringt das andere), sonst nur den des PCs.
 * „Gemeinsam noch“ ist eine Schätzung: der kleinere der beiden Reste (jedes Gerät überspringt, was das andere geliefert hat).
 */
@Composable
private fun TeamRow(title: String, rem: Int, tot: Int, calc: Int, took: Int, phone: PcTasks.Work?, p: String) {
    if (phone != null && phone.run && PhoneLink.connected) {
        val left = minOf(rem, phone.rem)
        val all = maxOf(tot, phone.tot).coerceAtLeast(1)
        ActivityRow(
            "$title · gemeinsam mit dem Smartphone",
            "noch etwa $left von $all$p\nPC (von vorn): $calc berechnet, $took übernommen · Smartphone (von hinten): ${phone.calc} berechnet, ${phone.took} übernommen",
            (all - left).toFloat() / all
        )
    } else ActivityRow(title, "noch $rem von $tot$p" + (if (took > 0) " · $took vom Smartphone übernommen" else ""), if (tot > 0) (tot - rem).toFloat() / tot else -1f)
}

@Composable
private fun ActivityRow(title: String, sub: String, progress: Float?) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            progress == null -> {}
            progress < 0f -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp), color = ORANGE)
            else -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = ORANGE)
        }
    }
}

// ---------------------------------------------------------------- Schnell-Sync

/** Frage vom Handy: Schnell-Sync umschalten? Groß in der Mitte, damit man es nicht übersieht. */
@Composable
fun InboxAskHost() {
    val txt = Inbox.askText ?: return
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Eingang übernehmen?", style = MaterialTheme.typography.headlineSmall) },
        text = { Text(txt) },
        confirmButton = { Button(onClick = { Inbox.answerAsk(true) }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text("Ja, übernehmen") } },
        dismissButton = { TextButton(onClick = { Inbox.answerAsk(false) }) { Text("Lass mal") } }
    )
}

@Composable
fun FastSyncHost() {
    val on = FastSync.ask ?: return
    AlertDialog(
        onDismissRequest = { },
        title = { Text(if (on) "Schnell-Sync einschalten?" else "Schnell-Sync ausschalten?", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Text(
                if (on) "Das Smartphone hat Schnell-Sync eingeschaltet. Neue Lieder gehen dann ohne vorherige Klang-ID ans Smartphone, die Klang-IDs werden später nachgeholt. " +
                    "Doppelte im Eingang erkennt der PC dann nur an Datei, Dateiname und Titel + Länge."
                else "Das Smartphone hat Schnell-Sync ausgeschaltet. Neue Lieder bekommen ihre Klang-ID, bevor sie ans Smartphone gehen."
            )
        },
        confirmButton = { Button(onClick = { FastSync.answer(true) }, colors = ButtonDefaults.buttonColors(containerColor = ORANGE, contentColor = Color.Black)) { Text(if (on) "Einschalten" else "Ausschalten") } },
        dismissButton = { TextButton(onClick = { FastSync.answer(false) }) { Text("Nein, so lassen") } }
    )
}

/** Zeile für die Optionen: Schalter + ⓘ; Rückmeldung vom Handy darunter. */
@Composable
fun FastSyncRow() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(Prefs.fastSync, { FastSync.set(it) })
            Text("Schnell-Sync")
            InfoButton(
                "Schnell-Sync",
                "Aus: Jedes neue Lied aus dem Eingang bekommt zuerst seine Klang-ID und geht dann ans Smartphone – die ID wandert gleich mit, das Smartphone muss sie nicht nochmal berechnen. Doppelte werden am Klang erkannt.\n\n" +
                    "An: Neue Lieder gehen sofort ans Smartphone. Klang-IDs werden danach nachgeholt (auf beiden Geräten), für den Sync sind sie nicht nötig. " +
                    "Doppelte im Eingang erkennt der PC dann nur an Datei, Dateiname und Titel + Länge.\n\n" +
                    "Der Schalter gilt auf beiden Geräten: Eine Änderung wird dem anderen Gerät gemeldet und muss dort bestätigt werden."
            )
        }
        FastSync.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
        if (Prefs.fastSyncUnsent) Text("Wird dem Smartphone gemeldet, sobald es verbunden ist", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- Prozess-Leiste unter der Titelzeile

/**
 * Immer sichtbar, sobald etwas läuft: Klang-IDs (nur was noch fehlt), Syncthing, Musikordner, Eingang – und der Hinweis
 * „Synchronisation verfügbar“ (wenn „Automatisch synchronisieren“ aus ist), mit Jetzt / Ausblenden.
 */
@Composable
fun ActivityStrip() {
    // nur was eine Antwort braucht bleibt hier; Status (läuft, verfügbar, Ergebnis) steht in der Glocke
    if (SyncAuto.askFromPhone) {
        // Große, mittige Frage statt schmaler Leiste – die Anfrage soll nicht übersehen werden
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { },
            icon = { Icon(Icons.Filled.Sync, null, Modifier.size(40.dp), tint = ORANGE) },
            title = { Text("Jetzt synchronisieren?") },
            text = { Text("Das Smartphone möchte Lieder, Playlists und Einstellungen abgleichen und wartet auf deine Antwort.") },
            confirmButton = { Button(onClick = { SyncAuto.answer(true) }) { Text("Jetzt synchronisieren") } },
            dismissButton = { TextButton(onClick = { SyncAuto.answer(false) }) { Text("Nicht jetzt") } }
        )
    }
}

/** Zeile für die Optionen: Schalter „Automatisch synchronisieren“ + ⓘ. */
@Composable
fun AutoSyncRow() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(SyncAuto.auto, { SyncAuto.switchAuto(it) })
        Text("Automatisch synchronisieren")
        InfoButton(
            "Automatisch synchronisieren",
            "Automatisch wird nur synchronisiert, wenn der Schalter auf beiden verbundenen Geräten an ist. Ist er auf einem Gerät aus, ruht die Synchronisation und läuft nur auf Knopfdruck.\n\n" +
                "Mit „Sync“ (unten links) wird einmal abgeglichen und danach wieder pausiert. Gibt es Änderungen, erscheint oben „Synchronisation verfügbar“; du kannst den Hinweis ausblenden."
        )
    }
}

/** Farbige Statuskarte oben in der Aktivität. */
@Composable
private fun StatusCard(color: Color, title: String, text: String?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.16f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, color = color)
            if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
