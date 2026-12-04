package de.musikplayer.desktop

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

private fun secs(ms: Long) = String.format(Locale.GERMANY, "%.1f s", ms / 1000.0)
private fun dbs(v: Double) = String.format(Locale.GERMANY, "%+.1f dB", v)
private fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/** Filter je Spalte: alle / nur geänderte / nur unveränderte. */
private enum class Chg(val label: String) { All("alle"), Yes("geändert"), No("unverändert") }
private enum class Src(val label: String) { All("alle"), Auto("automatisch"), Manual("von Hand") }

/**
 * Optionen › „Stille & Lautstärke“ – nutzt das ganze Fenster: oben Schalter und Stand der Messung, darunter gleich die Liste
 * (Spalten, Filter, Sortieren per Klick auf die Spaltenköpfe, Hörprobe nur innerhalb der Liste, Feinschnitt je Lied).
 */
@Composable
fun AdjustPage(modifier: Modifier = Modifier) {
    PcAdjust.tick; AdjShared.tick
    var sub by remember { mutableStateOf(0) }
    var fine by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var fAnf by remember { mutableStateOf(Chg.All) }
    var fEnd by remember { mutableStateOf(Chg.All) }
    var fSrc by remember { mutableStateOf(Src.All) }
    var sortCol by remember { mutableStateOf(-1) }
    var desc by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PcTrack?>(null) }
    var showConf by remember { mutableStateOf(false) }
    var warnOff by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val total = PcLibrary.tracks.size
    val analyzed = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.running) { PcAdjust.analyzedCount() }
    val stale = remember(PcLibrary.tracks, PcAdjust.tick, PcAdjust.thr) { PcAdjust.staleSilenceCount() }
    var collapsed by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Liste nach unten gescrollt: Kopfbereich klappt von selbst ein
    LaunchedEffect(listState) { androidx.compose.runtime.snapshotFlow { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 40 }.collect { if (it) collapsed = true } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (!collapsed) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // --- Schalter und Messung (kompakt) ---
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Switch(PcAdjust.skipSilence, { v -> if (!v) warnOff = "Stille überspringen" to { PcAdjust.skipSilence = false; PcAdjust.save(); AdjShared.cfgChanged() } else { PcAdjust.skipSilence = true; PcAdjust.save(); AdjShared.cfgChanged() } })
            Text("Stille am Anfang und Ende überspringen")
            InfoButton("Stille überspringen", "Beim Abspielen wird die Stille vor dem ersten und nach dem letzten Ton übersprungen. Die Dateien bleiben unverändert. Von Hand gesetzte Schnitte gelten immer.")
            Switch(PcAdjust.normalize, { v -> if (!v) warnOff = "Lautstärke angleichen" to { PcAdjust.normalize = false; PcAdjust.save(); AdjShared.cfgChanged() } else { PcAdjust.normalize = true; PcAdjust.save(); AdjShared.cfgChanged() } }, Modifier.padding(start = 16.dp))
            Text("Lautstärke angleichen")
            InfoButton("Lautstärke angleichen", "Leise Lieder werden beim Abspielen angehoben, laute abgesenkt – auf die Ziel-Lautheit (Standard −14 LUFS wie Spotify). Von Hand eingestellte Lautstärke gilt immer. Die Dateien bleiben unverändert.")
            Switch(PcAdjust.ignoreBlocked, { PcAdjust.ignoreBlocked = it; PcAdjust.save(); PcAdjust.tick2(); AdjShared.cfgChanged() }, Modifier.padding(start = 16.dp))
            Text("Gesperrte ignorieren")
            InfoButton("Gesperrte ignorieren", "Gesperrte Lieder werden nicht gemessen, nicht angepasst und stehen nicht in der Liste – am PC und am Smartphone.")
        }
        // --- Einstellung auf einem anderen Gerät geändert: übernehmen? ---
        AdjShared.pending?.let { c ->
            val mine = AdjShared.Cfg(PcAdjust.skipSilence, PcAdjust.normalize, PcAdjust.ignoreBlocked, AdjShared.accept, 0L)
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Am Smartphone wurde eine Einstellung geändert – übernehmen?", color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
                    for (l in mine.diffTo(c)) Text("• $l", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                TextButton(onClick = { AdjShared.takeCfg() }) { Text("Übernehmen", color = ORANGE) }
                TextButton(onClick = { AdjShared.keepCfg() }) { Text("Meine behalten") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Switch(AdjShared.accept, { AdjShared.accept = it; AdjShared.cfgChanged() })
            Text("Einstellungen vom anderen Gerät automatisch übernehmen", style = MaterialTheme.typography.bodyMedium)
            InfoButton("Automatisch übernehmen", "Aus: Ändert du am Smartphone einen der Schalter oben, fragt der PC nach, ob er ihn übernehmen soll (und umgekehrt). An: Änderungen werden ohne Nachfrage übernommen. Diese Einstellung gilt auf beiden Geräten gleich.")
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Gemessen: $analyzed von $total" + (if (stale > 0) " · $stale mit alter Empfindlichkeit" else ""), style = MaterialTheme.typography.bodyMedium)
            Switch(PcAdjust.autoRun, { PcAdjust.autoRun = it; PcAdjust.save() }, Modifier.padding(start = 16.dp))
            Text("Neue Lieder automatisch im Hintergrund messen", style = MaterialTheme.typography.bodyMedium)
            Box(Modifier.weight(1f))
            if (PcAdjust.running) TextButton(onClick = { PcAdjust.stop() }) { Text("Abbrechen") }
            else {
                TextButton(onClick = { PcAdjust.start(false) }, enabled = PcAdjust.countNew() > 0) { Text("Neue messen") }
                TextButton(onClick = { PcAdjust.start(true) }) { Text("Alle neu messen") }
            }
            TextButton(onClick = { fine = !fine }) {
                Text("Feineinstellung"); Icon(if (fine) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
            }
        }
        if (PcAdjust.running) {
            LinearProgressIndicator(progress = { if (PcAdjust.batchTotal > 0) PcAdjust.batchDone.toFloat() / PcAdjust.batchTotal else 0f }, modifier = Modifier.fillMaxWidth())
            Text("${PcAdjust.batchDone} von ${PcAdjust.batchTotal} – läuft im Hintergrund", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PcAdjust.result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (fine) FineSettings()
        // --- Konflikte zwischen PC und Handy ---
        val confs = AdjShared.conflicts
        if (confs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).clickable { showConf = !showConf }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⚠ ${confs.size} Lied${if (confs.size == 1) "" else "er"} wurde${if (confs.size == 1) "" else "n"} am PC und am Smartphone verschieden angepasst – bitte entscheiden", Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                Icon(if (showConf) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
            }
            if (showConf) ConflictList(confs)
        }
        warnOff?.let { (name, act) ->
            AlertDialog(
                onDismissRequest = { warnOff = null },
                title = { Text("„$name“ ausschalten?") },
                text = { Text("Das gilt dann auf allen deinen Geräten (am Smartphone fragt die App nach oder übernimmt es, je nach Einstellung). Gespeicherte Schnitte und Lautstärken bleiben erhalten, wirken aber nicht mehr.") },
                confirmButton = { TextButton(onClick = { act(); warnOff = null }) { Text("Ausschalten", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { warnOff = null }) { Text("Abbrechen") } }
            )
        }
      }
        // Griff: anklicken oder mit der Maus nach oben schieben = einklappen, nach unten = ausklappen
        Box(
            Modifier.fillMaxWidth().height(20.dp).clickable { collapsed = !collapsed }
                .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -4f) collapsed = true else if (dy > 4f) collapsed = false } },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.width(56.dp).height(5.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(3.dp)))
            Icon(if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess, null, Modifier.align(Alignment.CenterEnd).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
        // --- Welche Lieder würden angepasst? ---
        val silence = remember(PcLibrary.tracks, PcAdjust.tick, AdjShared.tick, PcAdjust.thr, PcAdjust.keepMs, PcAdjust.tailMs, PcAdjust.ignoreBlocked, PcShared.tick, showAll) { PcAdjust.silenceRows(showAll) }
        val loud = remember(PcLibrary.tracks, PcAdjust.tick, AdjShared.tick, PcAdjust.target, PcAdjust.ignoreBlocked, PcShared.tick, showAll) { PcAdjust.loudRows(showAll) }
        fun matches(r: PcAdjust.Row): Boolean {
            if (q.isNotBlank() && !(r.t.title + " " + r.t.artist + " " + r.t.fileName).contains(q.trim(), true)) return false
            if (fSrc == Src.Auto && !r.auto) return false
            if (fSrc == Src.Manual && r.auto) return false
            if (sub == 0) {
                if (fAnf == Chg.Yes && r.headMs <= 0 || fAnf == Chg.No && r.headMs > 0) return false
                if (fEnd == Chg.Yes && r.tailMs <= 0 || fEnd == Chg.No && r.tailMs > 0) return false
            }
            return true
        }
        val base = if (sub == 0) silence else loud
        val shown = remember(base, q, fAnf, fEnd, fSrc, sortCol, desc, sub) {
            val l = base.filter { matches(it) }
            val ci = String.CASE_INSENSITIVE_ORDER
            val cmp: Comparator<PcAdjust.Row>? = when (sortCol) {
                0 -> Comparator { x, y -> ci.compare(x.t.title.ifBlank { x.t.fileName }, y.t.title.ifBlank { y.t.fileName }) }
                1 -> Comparator { x, y -> ci.compare(x.t.artist, y.t.artist) }
                2 -> if (sub == 0) Comparator { x, y -> x.headMs.compareTo(y.headMs) } else Comparator { x, y -> x.lufs.compareTo(y.lufs) }
                3 -> if (sub == 0) Comparator { x, y -> x.tailMs.compareTo(y.tailMs) } else Comparator { x, y -> (x.gainDb ?: 0.0).compareTo(y.gainDb ?: 0.0) }
                4 -> Comparator { x, y -> x.t.durationMs.compareTo(y.t.durationMs) }
                else -> null
            }
            if (cmp == null) l else l.sortedWith(if (desc) cmp.reversed() else cmp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(sub == 0, { sub = 0; sortCol = -1 }, label = { Text("Stille (${silence.size})") })
            FilterChip(sub == 1, { sub = 1; sortCol = -1 }, label = { Text("Lautstärke (${loud.size})") })
            OutlinedTextField(q, { q = it }, label = { Text("Suchen") }, singleLine = true, modifier = Modifier.width(220.dp))
            if (sub == 0) {
                FilterMenu("Anfang", fAnf.label, Chg.values().map { it.label }) { fAnf = Chg.values()[it] }
                FilterMenu("Ende", fEnd.label, Chg.values().map { it.label }) { fEnd = Chg.values()[it] }
            }
            FilterMenu("Quelle", fSrc.label, Src.values().map { it.label }) { fSrc = Src.values()[it] }
            FilterChip(showAll, { showAll = !showAll }, label = { Text("auch unveränderte") })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${shown.size} von ${base.size} Liedern" + (if (sub == 0) " · Häkchen = anwenden. „Übernehmen“ legt die Schnitte fest und gibt sie ans Smartphone weiter." else " · Häkchen = anwenden."),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val autoRows = shown.filter { it.auto }
            TextButton(onClick = { if (sub == 0) PcAdjust.commitSilence(autoRows) else PcAdjust.commitGain(autoRows) }, enabled = autoRows.isNotEmpty()) { Text("Alle ${autoRows.size} übernehmen") }
            TextButton(onClick = { if (sub == 0) PcAdjust.setTrim(shown.map { it.t }, true) else PcAdjust.setNorm(shown.map { it.t }, true) }, enabled = shown.isNotEmpty()) { Text("Alle anwenden") }
            TextButton(onClick = { if (sub == 0) PcAdjust.setTrim(shown.map { it.t }, false) else PcAdjust.setNorm(shown.map { it.t }, false) }, enabled = shown.isNotEmpty()) { Text("Keine") }
            TextButton(onClick = { PcAdjust.resetManual(shown.filter { !it.auto }, sub == 0) }, enabled = shown.any { !it.auto }) { Text("Von Hand zurücksetzen") }
        }
        // --- Tabelle ---
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(44.dp))
            HeadCell("Titel", 0, sortCol, desc, Modifier.weight(3f)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
            HeadCell("Interpret", 1, sortCol, desc, Modifier.weight(2f)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
            if (sub == 0) {
                HeadCell("Dauer", 4, sortCol, desc, Modifier.width(70.dp)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
                HeadCell("Anfang", 2, sortCol, desc, Modifier.width(110.dp)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
                HeadCell("Ende", 3, sortCol, desc, Modifier.width(110.dp)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
            } else {
                HeadCell("Lautheit", 2, sortCol, desc, Modifier.width(110.dp)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
                HeadCell("Änderung", 3, sortCol, desc, Modifier.width(110.dp)) { c -> if (sortCol != c) { sortCol = c; desc = false } else if (!desc) desc = true else { sortCol = -1; desc = false } }
            }
            Text("Quelle", Modifier.width(90.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Box(Modifier.width(100.dp))
        }
        if (shown.isEmpty()) Text(if (analyzed == 0) "Noch nichts gemessen – oben „Neue messen“." else "Nichts zu ändern (oder durch die Filter ausgeblendet).", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ScrollColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            itemsIndexed(shown, key = { _, r -> r.t.rel }) { idx, r ->
                val on = if (sub == 0) PcAdjust.trimOn(r.t) else PcAdjust.normOn(r.t)
                val playingNow = AdjustPreview.current?.rel == r.t.rel
                Row(
                    Modifier.fillMaxWidth().background(if (playingNow) ORANGE.copy(alpha = 0.14f) else Color.Transparent).padding(vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(on, { if (sub == 0) PcAdjust.setTrim(listOf(r.t), it) else PcAdjust.setNorm(listOf(r.t), it) }, Modifier.width(44.dp))
                    Text(r.t.title.ifBlank { r.t.fileName }, Modifier.weight(3f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(r.t.artist, Modifier.weight(2f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (sub == 0) {
                        Text(if (r.t.durationMs > 0) clock(r.t.durationMs) else "–", Modifier.width(70.dp), style = MaterialTheme.typography.bodySmall)
                        Text(if (r.headMs > 0) "−${secs(r.headMs)}" else "–", Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium, color = if (r.headMs > 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (r.tailMs > 0) "−${secs(r.tailMs)}" else "–", Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium, color = if (r.tailMs > 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(if (r.lufs != 0.0) String.format(Locale.GERMANY, "%.1f LUFS", r.lufs) else "–", Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
                        Text(dbs(r.gainDb ?: 0.0), Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium, color = ORANGE)
                    }
                    Text(if (r.auto) "automatisch" else "von Hand", Modifier.width(90.dp), style = MaterialTheme.typography.bodySmall, color = if (r.auto) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE)
                    Row(Modifier.width(100.dp), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { if (playingNow) AdjustPreview.stop() else AdjustPreview.play(shown.map { it.t }, idx) }, Modifier.size(32.dp)) {
                            Icon(if (playingNow) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Hörprobe", tint = ORANGE)
                        }
                        IconButton(onClick = { editing = r.t }, Modifier.size(32.dp)) { Icon(Icons.Filled.ContentCut, "Feinschnitt", tint = ORANGE) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
        PreviewStrip()
    }
    editing?.let { t -> CutEditor(t) { editing = null } }
}

@Composable
private fun HeadCell(label: String, col: Int, sortCol: Int, desc: Boolean, modifier: Modifier, click: (Int) -> Unit) {
    Text(label + if (sortCol == col) (if (desc) " ▼" else " ▲") else "", modifier.clickable { click(col) }, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
private fun FilterMenu(title: String, current: String, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(current != options.first(), { open = true }, label = { Text("$title: $current") })
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((i, o) in options.withIndex()) androidx.compose.material3.DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(i) })
        }
    }
}

@Composable
private fun FineSettings() {
    fun db(thr: Int) = String.format(Locale.GERMANY, "%.0f dB", 20 * log10(thr.coerceAtLeast(1) / 32768.0))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Empfindlichkeit für Stille: ${db(PcAdjust.thr)}", Modifier.width(300.dp))
            Slider(PcAdjust.thr.toFloat(), { PcAdjust.thr = it.roundToInt() }, valueRange = 5f..300f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
            InfoButton("Empfindlichkeit", "Alles leiser als dieser Pegel gilt als Stille. Kleiner = nur echte Stille wird übersprungen. Nach einer Änderung müssen die Lieder neu gemessen werden („Alle neu messen“).")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vorlauf (bleibt vorn): ${PcAdjust.keepMs} ms", Modifier.width(300.dp))
            Slider(PcAdjust.keepMs.toFloat(), { PcAdjust.keepMs = ((it / 50).roundToInt() * 50) }, valueRange = 0f..2000f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nachlauf (bleibt hinten): ${PcAdjust.tailMs} ms", Modifier.width(300.dp))
            Slider(PcAdjust.tailMs.toFloat(), { PcAdjust.tailMs = ((it / 100).roundToInt() * 100) }, valueRange = 0f..3000f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ziel-Lautheit: ${String.format(Locale.GERMANY, "%.0f", PcAdjust.target)} LUFS", Modifier.width(300.dp))
            Slider(PcAdjust.target.toFloat(), { PcAdjust.target = it.roundToInt().toDouble() }, valueRange = -23f..-8f, onValueChangeFinished = { PcAdjust.save() }, modifier = Modifier.width(260.dp))
        }
    }
}

/** Steuerung der Hörprobe: nur die angezeigte Liste, kein Zufall, kein Wiederholen, keine Vorschläge. */
@Composable
private fun PreviewStrip() {
    val cur = AdjustPreview.current
    var pos by remember { mutableStateOf(0L) }
    LaunchedEffect(cur) { while (cur != null) { pos = AdjustPreview.position(); delay(250) } }
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { AdjustPreview.prev() }, enabled = cur != null) { Icon(Icons.Filled.SkipPrevious, "Zurück") }
        IconButton(onClick = { AdjustPreview.toggle() }, enabled = cur != null) { Icon(if (AdjustPreview.paused || cur == null) Icons.Filled.PlayArrow else Icons.Filled.Pause, "Pause") }
        IconButton(onClick = { AdjustPreview.next() }, enabled = cur != null) { Icon(Icons.Filled.SkipNext, "Weiter") }
        IconButton(onClick = { AdjustPreview.stop() }, enabled = cur != null) { Icon(Icons.Filled.Stop, "Stopp") }
        Text(if (cur != null) "${cur.title.ifBlank { cur.fileName }} · ${clock(pos)}" else "Hörprobe: Lied in der Liste anklicken (▶) – es spielt nur diese Liste, ohne Zufall und ohne Vorschläge.",
            Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        FilterChip(!AdjustPreview.adjusted, { AdjustPreview.setMode(false) }, label = { Text("Vorher") })
        Box(Modifier.width(6.dp))
        FilterChip(AdjustPreview.adjusted, { AdjustPreview.setMode(true) }, label = { Text("Nachher") })
    }
}

@Composable
private fun ConflictList(confs: List<AdjShared.Conflict>) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (c in confs) {
            val t = PcLibrary.tracks.firstOrNull { it.rel.equals(c.rel, true) }
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(8.dp)) {
                Text(t?.let { it.title.ifBlank { it.fileName } } ?: c.rel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Dieser PC: ${c.mine.describe()}", style = MaterialTheme.typography.bodySmall)
                Text("Smartphone: ${c.theirs.describe()}", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { AdjShared.resolve(c, true) }) { Text("PC behalten", color = ORANGE) }
                    TextButton(onClick = { AdjShared.resolve(c, false) }) { Text("Smartphone übernehmen", color = ORANGE) }
                }
            }
        }
    }
}

/** Feinschnitt: Verlauf der Lautstärke, Regler für Anfang, Ende und Lautstärke, Hörproben – gilt am PC und (per Abgleich) am Handy. */
@Composable
private fun CutEditor(t: PcTrack, onClose: () -> Unit) {
    val dur = t.durationMs.coerceAtLeast(1000L)
    val manual = remember(t) { AdjShared.of(t.rel) }
    val sug = remember(t) { PcAdjust.suggestion(t) }
    var s by remember { mutableStateOf((manual?.s?.takeIf { it >= 0 } ?: sug.first.takeIf { it >= 0 } ?: 0L).toFloat()) }
    var e by remember { mutableStateOf((manual?.e?.takeIf { it >= 0 } ?: sug.second.takeIf { it >= 0 } ?: dur).toFloat()) }
    var g by remember { mutableStateOf((manual?.g ?: (if (PcAdjust.measuredLufs(t) != null) sug.third else null) ?: 0.0).toFloat()) }
    var wave by remember { mutableStateOf<FloatArray?>(null) }
    var pos by remember { mutableStateOf(0L) }
    LaunchedEffect(t) {
        val f = PcLibrary.fileOf(t)
        wave = if (f != null) withContext(Dispatchers.IO) { PcAdjust.waveform(f, t.durationMs) } else null
    }
    LaunchedEffect(Unit) { while (true) { pos = AdjustPreview.position(); delay(100) } }
    DisposableEffectStop()
    fun nudge(v: Float, d: Long) = (v + d).coerceIn(0f, dur.toFloat())
    AlertDialog(
        onDismissRequest = { AdjustPreview.stop(); onClose() },
        title = { Text("Feinschnitt · ${t.title.ifBlank { t.fileName }}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.width(720.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dauer ${clock(dur)} · Anfang ab ${secs(s.toLong())} · Ende bei ${secs(e.toLong())} · Lautstärke ${dbs(g.toDouble())}", style = MaterialTheme.typography.bodySmall)
                val w = wave
                Canvas(Modifier.fillMaxWidth().height(110.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
                    val n = w?.size ?: 0
                    if (w != null && n > 0) {
                        val bw = size.width / n
                        for (i in 0 until n) {
                            val ms = dur * i / n
                            val inside = ms >= s && ms <= e
                            val h = (w[i] * size.height).coerceAtLeast(1f)
                            drawRect(if (inside) ORANGE else Color.Gray.copy(alpha = 0.5f), Offset(i * bw, (size.height - h) / 2), Size(bw.coerceAtLeast(1f), h))
                        }
                    }
                    val xs = size.width * (s / dur); val xe = size.width * (e / dur)
                    drawRect(Color.Red, Offset(xs - 1f, 0f), Size(2f, size.height))
                    drawRect(Color.Red, Offset(xe - 1f, 0f), Size(2f, size.height))
                    if (AdjustPreview.current != null) drawRect(Color.White, Offset(size.width * (pos.coerceAtMost(dur).toFloat() / dur) - 1f, 0f), Size(2f, size.height))
                }
                if (w == null) Text("Verlauf wird berechnet …", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Anfang", Modifier.width(70.dp))
                    Slider(s, { s = it.coerceAtMost(e - 500f) }, valueRange = 0f..dur.toFloat(), modifier = Modifier.weight(1f))
                    TextButton(onClick = { s = nudge(s, -100).coerceAtMost(e - 500f) }) { Text("−0,1 s") }
                    TextButton(onClick = { s = nudge(s, 100).coerceAtMost(e - 500f) }) { Text("+0,1 s") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ende", Modifier.width(70.dp))
                    Slider(e, { e = it.coerceAtLeast(s + 500f) }, valueRange = 0f..dur.toFloat(), modifier = Modifier.weight(1f))
                    TextButton(onClick = { e = nudge(e, -100).coerceAtLeast(s + 500f) }) { Text("−0,1 s") }
                    TextButton(onClick = { e = nudge(e, 100).coerceAtLeast(s + 500f) }) { Text("+0,1 s") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Lautstärke", Modifier.width(70.dp))
                    Slider(g, { g = (it * 10).roundToInt() / 10f }, valueRange = -12f..12f, modifier = Modifier.weight(1f))
                    TextButton(onClick = { g = 0f }) { Text("0 dB") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { AdjustPreview.playRaw(t, (s.toLong() - 1500).coerceAtLeast(0), (s.toLong() + 5000).coerceAtMost(dur), g.toDouble()) }) { Text("Anfang hören") }
                    TextButton(onClick = { AdjustPreview.playRaw(t, (e.toLong() - 6000).coerceAtLeast(0), e.toLong().let { if (it >= dur - 100) 0L else it }, g.toDouble()) }) { Text("Ende hören") }
                    TextButton(onClick = { AdjustPreview.playRaw(t, s.toLong(), e.toLong().let { if (it >= dur - 100) 0L else it }, g.toDouble()) }) { Text("Nachher ganz") }
                    TextButton(onClick = { AdjustPreview.playRaw(t, 0, 0, 0.0) }) { Text("Original") }
                    TextButton(onClick = { AdjustPreview.stop() }) { Text("Stopp") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                AdjustPreview.stop()
                val ss = s.toLong().let { if (it < 50) -1L else it }
                val ee = e.toLong().let { if (it >= dur - 100) -1L else it }
                val gg = g.toDouble().let { if (abs(it) < 0.05) null else it }
                PcAdjust.setManual(t, ss, ee, gg); onClose()
            }) { Text("Übernehmen", color = ORANGE) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { AdjustPreview.stop(); PcAdjust.setManual(t, -1L, -1L, null); onClose() }) { Text("Automatik") }
                TextButton(onClick = { AdjustPreview.stop(); onClose() }) { Text("Abbrechen") }
            }
        }
    )
}

@Composable
private fun DisposableEffectStop() {
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { AdjustPreview.stop() } }
}
