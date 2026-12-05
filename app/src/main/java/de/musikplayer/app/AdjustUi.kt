package de.musikplayer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private fun aSecs(ms: Long) = String.format(Locale.GERMANY, "%.1f s", ms / 1000.0)
private fun aDb(v: Double) = String.format(Locale.GERMANY, "%+.1f dB", v)

private val ADJ_CHG = listOf("alle", "geändert", "unverändert")
private val ADJ_SRC = listOf("alle", "automatisch", "von Hand")

private const val ADJ_INFO =
    "Hier siehst du, was die App beim Abspielen am Anfang/Ende wegschneidet (Stille) und bei welchen Liedern sie die Lautstärke ändert.\n\n" +
        "• Spalten Anfang/Ende: wie viel wegfällt. Filter: nur Lieder, bei denen Anfang bzw. Ende angefasst wird (oder nicht).\n" +
        "• ▶ spielt nur die angezeigte Liste (kein Zufall, keine Vorschläge). Vorher = Original, Nachher = angepasst.\n" +
        "• ✂ Feinschnitt: Anfang, Ende und Lautstärke mit Reglern einstellen und anhören.\n" +
        "• „Alle übernehmen“ legt die gemessenen Werte für die gefilterten Lieder fest – sie gehen dann auch an den PC, der nicht mehr messen muss.\n" +
        "• Häkchen aus = dieses Lied nie anpassen. „Gesperrte ignorieren“ gilt auf beiden Geräten.\n" +
        "• Ist dasselbe Lied auf verbundenen Geräten verschieden eingestellt, erscheint oben ein Hinweis zum Entscheiden."

/** „Stille & Lautstärke“: eine Übersicht wie am PC – Tabelle mit Filtern, Hörprobe nur mit der Liste, Feinschnitt je Lied. */
@Composable
fun AdjustPage(vm: MusicViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    AdjustShared.tick; vm.silenceTick
    LaunchedEffect(Unit) { AdjustShared.init(ctx); vm.startTrimSync(force = true) }
    DisposableEffect(Unit) { onDispose { vm.adjustStop() } }
    var sub by rememberSaveable { mutableStateOf(0) }
    var showSet by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    var fAnf by rememberSaveable { mutableStateOf(0) }
    var fEnd by rememberSaveable { mutableStateOf(0) }
    var fSrc by rememberSaveable { mutableStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(1) }
    var showConf by remember { mutableStateOf(false) }
    // Einstellungen standardmäßig eingeklappt, damit die Liste Platz hat und scrollbar bleibt
    var showHead by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Track?>(null) }
    var showFine by remember { mutableStateOf(false) }
    var warnOff by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    warnOff?.let { (name, act) ->
        AlertDialog(
            onDismissRequest = { warnOff = null },
            title = { Text("„$name“ ausschalten?") },
            text = { Text("Das gilt dann auf allen deinen Geräten (der PC fragt nach oder übernimmt es, je nach Einstellung). Gespeicherte Schnitte und Lautstärken bleiben erhalten, wirken aber nicht mehr.") },
            confirmButton = { TextButton(onClick = { act(); warnOff = null }) { Text("Ausschalten", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { warnOff = null }) { Text("Abbrechen") } }
        )
    }
    if (showFine) SilenceDialog { showFine = false }
    val sortS = rememberSortChoice(vm, "adj.s", listOf(false, false, true, true, true))
    val sortL = rememberSortChoice(vm, "adj.l", listOf(false, false, false, true))
    val sortSOpts = listOf(SortOpt("Name", Icons.Filled.Timer), SortOpt("Interpret", Icons.Filled.Timer), SortOpt("Anfang", Icons.Filled.SkipPrevious), SortOpt("Ende", Icons.Filled.SkipNext), SortOpt("Dauer", Icons.Filled.Timer))
    val sortLOpts = listOf(SortOpt("Name", Icons.Filled.Timer), SortOpt("Interpret", Icons.Filled.Timer), SortOpt("Lautheit", Icons.Filled.Timer), SortOpt("Änderung", Icons.Filled.Timer))
    val silence = remember(vm.tracks, vm.silenceTick, AdjustShared.tick, showAll, AdjustShared.ignoreBlocked, Store.blockedTracks) { AdjustShared.silenceRows(showAll) }
    val loud = remember(vm.tracks, vm.silenceTick, AdjustShared.tick, showAll, AdjustShared.ignoreBlocked, AdjustShared.target, Store.blockedTracks) { AdjustShared.loudRows(showAll) }
    val base = if (sub == 0) silence else loud
    val shown = remember(base, q, fAnf, fEnd, fSrc, sub, sortS.index, sortS.desc, sortL.index, sortL.desc) {
        val l = base.filter { r ->
            if (q.isNotBlank() && !(r.t.title + " " + r.t.artist).contains(q.trim(), true)) return@filter false
            if (fSrc == 1 && !r.auto || fSrc == 2 && r.auto) return@filter false
            if (sub == 0) {
                if (fAnf == 1 && r.head <= 0 || fAnf == 2 && r.head > 0) return@filter false
                if (fEnd == 1 && r.tail <= 0 || fEnd == 2 && r.tail > 0) return@filter false
            }
            true
        }
        val ci = String.CASE_INSENSITIVE_ORDER
        if (sub == 0) {
            val asc = when (sortS.index) {
                0 -> l.sortedWith { a, b -> ci.compare(a.t.title, b.t.title) }
                1 -> l.sortedWith { a, b -> ci.compare(a.t.artist, b.t.artist) }
                2 -> l.sortedBy { it.head }
                3 -> l.sortedBy { it.tail }
                else -> l.sortedBy { it.t.durationMs }
            }
            sortS.apply(asc)
        } else {
            val asc = when (sortL.index) {
                0 -> l.sortedWith { a, b -> ci.compare(a.t.title, b.t.title) }
                1 -> l.sortedWith { a, b -> ci.compare(a.t.artist, b.t.artist) }
                2 -> l.sortedBy { it.lufs ?: 0.0 }
                else -> l.sortedBy { it.gainDb ?: 0.0 }
            }
            sortL.apply(asc)
        }
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Stille & Lautstärke", onBack, info = ADJ_INFO)
        // --- Einstellung am PC geändert: übernehmen? ---
        AdjustShared.pending?.let { c ->
            val mine = AdjustShared.Cfg(Store.skipSilence, AdjustShared.autoNormalize, AdjustShared.ignoreBlocked, AdjustShared.accept, 0L)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp)) {
                Text("Am PC wurde eine Einstellung geändert – übernehmen?", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                for (l in mine.diffTo(c)) Text("• $l", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Row { 
                    TextButton(onClick = { AdjustShared.takeCfg(ctx) }) { Text("Übernehmen") }
                    TextButton(onClick = { AdjustShared.keepCfg(ctx) }) { Text("Meine behalten") }
                }
            }
        }
        // --- Schalter und Messstand immer sichtbar (wie am PC), Feineinstellung einklappbar ---
        if (showHead) Column(Modifier.padding(horizontal = 16.dp)) {
            AdjSwitch("Stille am Anfang und Ende überspringen", Store.skipSilence) { v ->
                if (v) { vm.setSkipSilence(true); AdjustShared.cfgChanged(ctx) }
                else warnOff = "Stille überspringen" to { vm.setSkipSilence(false); AdjustShared.cfgChanged(ctx) }
            }
            AdjSwitch("Lautstärke angleichen (beim Abspielen)", AdjustShared.autoNormalize) { v ->
                if (v) { AdjustShared.autoNormalize = true; AdjustShared.cfgChanged(ctx) }
                else warnOff = "Lautstärke angleichen" to { AdjustShared.autoNormalize = false; AdjustShared.cfgChanged(ctx) }
            }
            AdjSwitch("Gesperrte ignorieren", AdjustShared.ignoreBlocked) { AdjustShared.ignoreBlocked = it; AdjustShared.cfgChanged(ctx) }
            AdjSwitch("Einstellungen vom PC automatisch übernehmen", AdjustShared.accept) { AdjustShared.accept = it; AdjustShared.cfgChanged(ctx) }
            AdjSwitch("Neue Lieder automatisch im Hintergrund messen", AdjustShared.autoRun) { AdjustShared.autoRun = it; AdjustShared.saveSettings(ctx); if (it) vm.adjustMeasure(false) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val gemessen = remember(vm.tracks, AdjustShared.tick, vm.silenceTick) { AdjustShared.measuredCount() }
            val stille = remember(vm.tracks, vm.silenceTick) { vm.tracks.count { Trim.known(it) } }
            Text("Gemessen: Stille $stille · Lautheit $gemessen von ${vm.tracks.size}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (vm.adjProgress != null) TextButton(onClick = { vm.adjustStopMeasure() }) { Text("Abbrechen") }
            else {
                TextButton(onClick = { vm.adjustMeasure(false) }) { Text("Neue messen") }
                TextButton(onClick = { vm.adjustMeasure(true) }) { Text("Alle neu") }
            }
        }
        Row(Modifier.fillMaxWidth().clickable { showHead = !showHead }.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Einstellungen", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(if (showHead) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
        }
        if (showHead) Row(Modifier.fillMaxWidth().clickable { showSet = !showSet }.padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Feineinstellung", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Icon(if (showSet) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
        }
        if (showHead && showSet) Column(Modifier.padding(horizontal = 16.dp)) {
            TextButton(onClick = { showFine = true }) { Text("Empfindlichkeit, Vorlauf, Nachlauf der Stille") }
            Text("Ziel-Lautheit: ${String.format(Locale.GERMANY, "%.0f", AdjustShared.target)} LUFS", style = MaterialTheme.typography.bodySmall)
            Slider(AdjustShared.target.toFloat(), { AdjustShared.target = it.roundToInt().toDouble() }, valueRange = -23f..-8f, onValueChangeFinished = { AdjustShared.saveSettings(ctx) })
        }
        vm.trimProgress?.let { (d, n) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Untersuche Stille $d von $n", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                LinearProgressIndicator(progress = { d.toFloat() / maxOf(1, n) }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
            }
        }
        vm.adjProgress?.let { (d, n) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Messe Lautheit $d von $n", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                LinearProgressIndicator(progress = { d.toFloat() / maxOf(1, n) }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
            }
        }
        // --- Konflikte ---
        val confs = AdjustShared.conflicts
        if (confs.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).clickable { showConf = !showConf }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⚠ ${confs.size} Lied${if (confs.size == 1) "" else "er"} auf beiden Geräten unterschiedlich angepasst – tippen zum Entscheiden", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                Icon(if (showConf) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
            }
            if (showConf) AdjConflicts(vm, confs)
        }
        // --- Reiter und Filter ---
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(sub == 0, { sub = 0 }, label = { Text("Stille (${silence.size})") })
            FilterChip(sub == 1, { sub = 1 }, label = { Text("Lautstärke (${loud.size})") })
            if (sub == 0) {
                AdjFilter("Anfang", ADJ_CHG, fAnf) { fAnf = it }
                AdjFilter("Ende", ADJ_CHG, fEnd) { fEnd = it }
            }
            AdjFilter("Quelle", ADJ_SRC, fSrc) { fSrc = it }
            FilterChip(showAll, { showAll = !showAll }, label = { Text("auch unveränderte") })
        }
        OutlinedTextField(q, { q = it }, label = { Text("Suchen") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp))
        ListToolbar("${shown.size} von ${base.size} Liedern", sort = { if (sub == 0) SortMenu(sortSOpts, sortS) else SortMenu(sortLOpts, sortL) }) {
            FilterChip(mode == 2, { mode = 2; vm.adjustSwitchMode(shown.map { it.t }, 2) }, label = { Text("Vorher") })
            Box(Modifier.width(4.dp))
            FilterChip(mode == 1, { mode = 1; vm.adjustSwitchMode(shown.map { it.t }, 1) }, label = { Text("Nachher") })
        }
        val autoRows = shown.filter { it.auto }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton(onClick = { if (sub == 0) AdjustShared.commitSilence(ctx, autoRows) else AdjustShared.commitGain(ctx, autoRows) }, enabled = autoRows.isNotEmpty()) { Text("Alle ${autoRows.size} übernehmen", color = ORANGE) }
            TextButton(onClick = { if (sub == 0) AdjustShared.setTrimOn(ctx, shown.map { it.t.path }, true) else AdjustShared.setNormOn(ctx, shown.map { it.t.path }, true) }, enabled = shown.isNotEmpty()) { Text("Alle anwenden") }
            TextButton(onClick = { if (sub == 0) AdjustShared.setTrimOn(ctx, shown.map { it.t.path }, false) else AdjustShared.setNormOn(ctx, shown.map { it.t.path }, false) }, enabled = shown.isNotEmpty()) { Text("Keine") }
            TextButton(onClick = { AdjustShared.resetManual(ctx, shown.filter { !it.auto }, sub == 0) }, enabled = shown.any { !it.auto }) { Text("Von Hand zurücksetzen") }
        }
        HorizontalDivider()
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (vm.trimProgress != null || vm.adjProgress != null) "Wird untersucht …" else "Nichts zu ändern (oder durch die Filter ausgeblendet)", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(shown, key = { _, r -> r.t.path }) { idx, r ->
                val on = if (sub == 0) AdjustShared.trimOn(r.t.path) else AdjustShared.normOn(r.t.path)
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { if (sub == 0) AdjustShared.setTrimOn(ctx, listOf(r.t.path), it) else AdjustShared.setNormOn(ctx, listOf(r.t.path), it) })
                    Column(Modifier.weight(1f)) {
                        Text(r.t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(r.t.artist + "  ·  " + formatDuration(r.t.durationMs), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (sub == 0) {
                                Text("Anfang " + if (r.head > 0) "−" + aSecs(r.head) else "–", style = MaterialTheme.typography.labelMedium, color = if (r.head > 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Ende " + if (r.tail > 0) "−" + aSecs(r.tail) else "–", style = MaterialTheme.typography.labelMedium, color = if (r.tail > 0) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(aDb(r.gainDb ?: 0.0), style = MaterialTheme.typography.labelMedium, color = ORANGE)
                                r.lufs?.let { Text(String.format(Locale.GERMANY, "%.1f LUFS", it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            Text(if (r.auto) "automatisch" else "von Hand", style = MaterialTheme.typography.labelSmall, color = if (r.auto) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE)
                        }
                    }
                    IconButton(onClick = { vm.adjustPlay(shown.map { it.t }, idx, mode) }) { Icon(Icons.Filled.PlayArrow, "Hörprobe", tint = ORANGE) }
                    IconButton(onClick = { editing = r.t }) { Icon(Icons.Filled.ContentCut, "Feinschnitt", tint = ORANGE) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
    editing?.let { t -> AdjCutEditor(vm, t) { editing = null } }
}

@Composable
private fun AdjSwitch(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(on, change)
    }
}

@Composable
private fun AdjFilter(title: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected != 0, { open = true }, label = { Text("$title: ${options[selected]}") })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((i, o) in options.withIndex()) DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(i) })
        }
    }
}

@Composable
private fun AdjConflicts(vm: MusicViewModel, confs: List<AdjustShared.Conflict>) {
    val ctx = LocalContext.current.applicationContext
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (c in confs) {
            val t = vm.tracks.firstOrNull { AdjustShared.key(it.path) == c.key }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(10.dp)) {
                Text(t?.title ?: c.key, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Dieses Smartphone: ${c.mine.describe()}", style = MaterialTheme.typography.bodySmall)
                Text("PC: ${c.theirs.describe()}", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { AdjustShared.resolve(ctx, c, true) }) { Text("Smartphone behalten", color = ORANGE) }
                    TextButton(onClick = { AdjustShared.resolve(ctx, c, false) }) { Text("PC übernehmen", color = ORANGE) }
                }
            }
        }
    }
}

/** Feinschnitt: Verlauf der Lautstärke, Regler für Anfang, Ende und Lautstärke, Hörproben. Gilt hier und (per Abgleich) am PC. */
@Composable
private fun AdjCutEditor(vm: MusicViewModel, t: Track, onClose: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val dur = t.durationMs.coerceAtLeast(1000L)
    val manual = remember(t) { AdjustShared.of(t.path) }
    val raw = remember(t) { Trim.rawClip(t) }
    val auto = remember(t) { AdjustShared.autoGain(t) }
    var s by remember { mutableStateOf((manual?.s?.takeIf { it >= 0 } ?: raw?.first ?: 0L).toFloat()) }
    var e by remember { mutableStateOf((manual?.e?.takeIf { it >= 0 } ?: raw?.second ?: dur).toFloat()) }
    var g by remember { mutableStateOf((manual?.g ?: auto ?: 0.0).toFloat().coerceIn(-12f, 12f)) }
    var wave by remember { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(t) { wave = withContext(Dispatchers.IO) { AdjustShared.waveform(t.path, t.durationMs) } }
    DisposableEffect(Unit) { onDispose { vm.adjustStop() } }
    fun nud(v: Float, d: Long) = (v + d).coerceIn(0f, dur.toFloat())
    AlertDialog(
        onDismissRequest = { vm.adjustStop(); onClose() },
        title = { Text("Feinschnitt · ${t.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Dauer ${formatDuration(dur)} · Anfang ab ${aSecs(s.toLong())} · Ende bei ${aSecs(e.toLong())} · ${aDb(g.toDouble())}", style = MaterialTheme.typography.bodySmall)
                val w = wave
                val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                Canvas(Modifier.fillMaxWidth().height(90.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))) {
                    val n = w?.size ?: 0
                    if (w != null && n > 0) {
                        val bw = size.width / n
                        for (i in 0 until n) {
                            val ms = dur * i / n
                            val inside = ms >= s && ms <= e
                            val h = (w[i] * size.height).coerceAtLeast(1f)
                            drawRect(if (inside) ORANGE else dim, Offset(i * bw, (size.height - h) / 2), Size(bw.coerceAtLeast(1f), h))
                        }
                    }
                    drawRect(Color.Red, Offset(size.width * (s / dur) - 1f, 0f), Size(2f, size.height))
                    drawRect(Color.Red, Offset(size.width * (e / dur) - 1f, 0f), Size(2f, size.height))
                }
                if (w == null) Text("Verlauf wird berechnet …", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Anfang", style = MaterialTheme.typography.labelMedium)
                Slider(s, { s = it.coerceAtMost(e - 500f) }, valueRange = 0f..dur.toFloat())
                Row {
                    TextButton(onClick = { s = nud(s, -100).coerceAtMost(e - 500f) }) { Text("−0,1 s") }
                    TextButton(onClick = { s = nud(s, 100).coerceAtMost(e - 500f) }) { Text("+0,1 s") }
                }
                Text("Ende", style = MaterialTheme.typography.labelMedium)
                Slider(e, { e = it.coerceAtLeast(s + 500f) }, valueRange = 0f..dur.toFloat())
                Row {
                    TextButton(onClick = { e = nud(e, -100).coerceAtLeast(s + 500f) }) { Text("−0,1 s") }
                    TextButton(onClick = { e = nud(e, 100).coerceAtLeast(s + 500f) }) { Text("+0,1 s") }
                }
                Text("Lautstärke", style = MaterialTheme.typography.labelMedium)
                Slider(g, { g = (it * 10).roundToInt() / 10f }, valueRange = -12f..12f)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { vm.adjustPlayRaw(t, (s.toLong() - 1500).coerceAtLeast(0), (s.toLong() + 5000).coerceAtMost(dur), g.toDouble()) }) { Text("Anfang hören") }
                    TextButton(onClick = { vm.adjustPlayRaw(t, (e.toLong() - 6000).coerceAtLeast(0), e.toLong().let { if (it >= dur - 100) 0L else it }, g.toDouble()) }) { Text("Ende hören") }
                    TextButton(onClick = { vm.adjustPlayRaw(t, s.toLong(), e.toLong().let { if (it >= dur - 100) 0L else it }, g.toDouble()) }) { Text("Nachher ganz") }
                    TextButton(onClick = { vm.adjustPlayRaw(t, 0, 0, 0.0) }) { Text("Original") }
                    TextButton(onClick = { vm.adjustStop() }) { Text("Stopp") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.adjustStop()
                val ss = s.toLong().let { if (it < 50) -1L else it }
                val ee = e.toLong().let { if (it >= dur - 100) -1L else it }
                val gg = g.toDouble().let { if (abs(it) < 0.05) null else it }
                AdjustShared.setManual(ctx, t.path, ss, ee, gg); onClose()
            }) { Text("Übernehmen", color = ORANGE) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.adjustStop(); AdjustShared.setManual(ctx, t.path, -1L, -1L, null); onClose() }) { Text("Automatik") }
                TextButton(onClick = { vm.adjustStop(); onClose() }) { Text("Abbrechen") }
            }
        }
    )
}
