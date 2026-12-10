package de.musikplayer.app

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Verified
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

private const val ADJ_INFO =
    "Hier siehst du, was die App beim Abspielen am Anfang/Ende wegschneidet (Stille) und bei welchen Liedern sie die Lautstärke ändert.\n\n" +
        "• Anfang/Ende antippen: genau diese Stelle anhören (was wegfällt, mit 1 s Vor- bzw. Nachlauf) und verschieben.\n" +
        "• Die Prozentzahl sagt, wie sicher ein Vorschlag ist. Ab 90 % gilt er als sicher – „Alle sicheren übernehmen“ nimmt nur diese.\n" +
        "• ✓ übernehmen (passt so), ⊘ ablehnen (dieses Lied nie anpassen); nochmal tippen = wieder offen. Entschiedenes steht unter „Erledigt“ und taucht nicht wieder als offen auf – auch nicht nach Umbenennen.\n" +
        "• ▶ spielt nur die angezeigte Liste (kein Zufall, keine Vorschläge). Vorher = Original, Nachher = angepasst. ✂ Feinschnitt: alles mit Reglern.\n" +
        "• Musik | Hörbücher: Hörbücher (und was du dort sonst gruppierst, z. B. Klingeltöne) werden getrennt von der Musik gemessen und entschieden.\n" +
        "• Entscheidungen gehen auch an den PC. „Gesperrte ignorieren“ gilt auf beiden Geräten.\n" +
        "• Ist dasselbe Lied auf verbundenen Geräten verschieden eingestellt, erscheint oben ein Hinweis zum Entscheiden."

/** „Stille & Lautstärke“: eine Übersicht wie am PC – Tabelle mit Filtern, Hörprobe nur mit der Liste, Feinschnitt je Lied. */
@Composable
fun AdjustPage(vm: MusicViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    AdjustShared.tick; vm.silenceTick
    // Hörbücher/Klingeltöne getrennt von der Musik bearbeiten (eigene Listen, eigene Messung)
    var books by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(books) { AdjustShared.init(ctx); vm.startTrimSync(force = true, books = books) }
    DisposableEffect(Unit) { onDispose { vm.adjustStop() } }
    var sub by rememberSaveable { mutableStateOf(0) }
    var showSet by rememberSaveable { mutableStateOf(false) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    var fAnf by rememberSaveable { mutableStateOf(0) }
    var fEnd by rememberSaveable { mutableStateOf(0) }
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
    val silence = remember(vm.tracks, vm.silenceTick, AdjustShared.tick, showAll, books, AdjustShared.ignoreBlocked, Store.blockedTracks, Store.trimOff) { AdjustShared.silenceRows(showAll, books) }
    val loud = remember(vm.tracks, vm.silenceTick, AdjustShared.tick, showAll, books, AdjustShared.ignoreBlocked, AdjustShared.target, Store.blockedTracks) { AdjustShared.loudRows(showAll, books) }
    val base = if (sub == 0) silence else loud
    // Sicherheit wie bei Namen & Interpreten: Sicher / Prüfen / alle offenen / Erledigt (übernommen oder abgelehnt)
    var view by rememberSaveable { mutableStateOf(0) }
    var byScore by rememberSaveable { mutableStateOf(false) }
    var cut by remember { mutableStateOf<Track?>(null) }
    val open = base.filter { it.state == AdjustShared.OPEN }
    val sureN = open.count { it.score >= AdjustShared.SURE }
    val doneN = base.size - open.size
    val shown = remember(base, q, fAnf, fEnd, view, byScore, sub, sortS.index, sortS.desc, sortL.index, sortL.desc) {
        val l = base.filter { r ->
            when (view) {
                0 -> if (r.state != AdjustShared.OPEN || r.score < AdjustShared.SURE) return@filter false
                1 -> if (r.state != AdjustShared.OPEN || r.score >= AdjustShared.SURE) return@filter false
                2 -> if (r.state != AdjustShared.OPEN) return@filter false
                else -> if (r.state == AdjustShared.OPEN) return@filter false
            }
            if (q.isNotBlank() && !(r.t.title + " " + r.t.artist).contains(q.trim(), true)) return@filter false
            if (sub == 0) {
                if (fAnf == 1 && r.head <= 0 || fAnf == 2 && r.head > 0) return@filter false
                if (fEnd == 1 && r.tail <= 0 || fEnd == 2 && r.tail > 0) return@filter false
            }
            true
        }
        val ci = String.CASE_INSENSITIVE_ORDER
        val sorted = if (sub == 0) {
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
        if (byScore) sorted.sortedBy { it.score } else sorted
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Stille & Lautstärke", onBack, info = ADJ_INFO)
        // Alles unter der Überschrift scrollt mit der Liste – so bleibt der ganze Bildschirm für die Lieder
        ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            item(key = "head") {
                Column {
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
                        val gemessen = remember(vm.tracks, AdjustShared.tick, vm.silenceTick, books) { AdjustShared.measuredCount(books) }
                        val scopeAll = remember(vm.tracks, vm.silenceTick, books) { AdjustShared.scope(books) }
                        val stille = remember(vm.tracks, vm.silenceTick, books) { scopeAll.count { Trim.known(it) } }
                        Text("Gemessen: Stille $stille · Lautheit $gemessen von ${scopeAll.size}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        if (vm.adjProgress != null) TextButton(onClick = { vm.adjustStopMeasure() }) { Text("Abbrechen") }
                        else {
                            TextButton(onClick = { vm.adjustMeasure(false, books) }) { Text("Neue messen") }
                            TextButton(onClick = { vm.adjustMeasure(true, books) }) { Text("Alle neu") }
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
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
                        FilterChip(!books, { books = false }, label = { Text("Musik") })
                        FilterChip(books, { books = true }, label = { Text("Hörbücher") })
                        FilterChip(sub == 0, { sub = 0 }, label = { Text("Stille (${silence.size})") })
                        FilterChip(sub == 1, { sub = 1 }, label = { Text("Lautstärke (${loud.size})") })
                        if (sub == 0) {
                            AdjFilter("Anfang", ADJ_CHG, fAnf) { fAnf = it }
                            AdjFilter("Ende", ADJ_CHG, fEnd) { fEnd = it }
                        }
                        FilterChip(showAll, { showAll = !showAll }, label = { Text("auch unveränderte") })
                    }
                    ScoreBar(
                        listOf(
                            ScoreSeg(Icons.Filled.Verified, "Sicher", sureN), ScoreSeg(Icons.Filled.Visibility, "Prüfen", open.size - sureN),
                            ScoreSeg(Icons.Filled.DoneAll, "Alle offenen", open.size), ScoreSeg(Icons.Filled.TaskAlt, "Erledigt", doneN)
                        ),
                        view, { view = it }, byScore, { byScore = !byScore }
                    )
                    OutlinedTextField(q, { q = it }, label = { Text("Suchen") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp))
                    ListToolbar("${shown.size} von ${base.size} Liedern", sort = { if (sub == 0) SortMenu(sortSOpts, sortS) else SortMenu(sortLOpts, sortL) }) {
                        FilterChip(mode == 2, { mode = 2; vm.adjustSwitchMode(shown.map { it.t }, 2) }, label = { Text("Vorher") })
                        Box(Modifier.width(4.dp))
                        FilterChip(mode == 1, { mode = 1; vm.adjustSwitchMode(shown.map { it.t }, 1) }, label = { Text("Nachher") })
                    }
                    val openShown = shown.filter { it.state == AdjustShared.OPEN }
                    val sureShown = openShown.filter { it.score >= AdjustShared.SURE }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
                        if (view < 3) {
                            TextButton(onClick = { AdjustShared.acceptRows(ctx, sureShown, sub == 0) }, enabled = sureShown.isNotEmpty()) { Text("Alle ${sureShown.size} sicheren übernehmen", color = ORANGE) }
                            if (view != 0) TextButton(onClick = { AdjustShared.acceptRows(ctx, openShown, sub == 0) }, enabled = openShown.isNotEmpty()) { Text("Alle ${openShown.size} übernehmen") }
                        } else {
                            TextButton(onClick = { AdjustShared.reopen(ctx, shown.map { it.t.path }, sub == 0) }, enabled = shown.isNotEmpty()) { Text("Alle ${shown.size} wieder öffnen") }
                        }
                    }
                    HorizontalDivider()
                    if (shown.isEmpty()) Text(
                        when {
                            vm.trimProgress != null || vm.adjProgress != null -> "Wird untersucht …"
                            view < 3 && open.isEmpty() -> "Alles erledigt"
                            else -> "Nichts zu zeigen (Filter)"
                        },
                        Modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            itemsIndexed(shown, key = { _, r -> r.t.path }) { idx, r -> AdjRow(vm, r, sub == 0, onPlay = { vm.adjustPlay(shown.map { it.t }, idx, mode) }, onCut = { cut = r.t }, onEdit = { editing = r.t }) }
        }
    }
    cut?.let { t -> CutPointDialog(vm, t) { cut = null } }
    editing?.let { t -> AdjCutEditor(vm, t) { editing = null } }
}

/**
 * Ein Lied in der Liste: Titel, was geändert wird (Anfang/Ende antippen = genau diese Stelle anhören und verschieben),
 * Sicherheit, und die Entscheidung: übernehmen (✓), ablehnen = nie anpassen (⊘), Feinschnitt (✂).
 */
@Composable
private fun AdjRow(vm: MusicViewModel, r: AdjustShared.Row, silence: Boolean, onPlay: () -> Unit, onCut: (Boolean) -> Unit, onEdit: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val rejected = r.state == AdjustShared.REJECTED
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = if (rejected) dim else MaterialTheme.colorScheme.onSurface)
                Text(r.t.artist + "  ·  " + formatDuration(r.t.durationMs), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = dim)
            }
            IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, "Hörprobe", tint = ORANGE) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (silence) {
                CutChip("Anfang", r.head, rejected) { onCut(true) }
                CutChip("Ende", r.tail, rejected) { onCut(false) }
            } else {
                Text(aDb(r.gainDb ?: 0.0), Modifier.clip(RoundedCornerShape(8.dp)).clickable { onEdit() }.padding(horizontal = 6.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge, color = if (rejected) dim else ORANGE)
                r.lufs?.let { Text(String.format(Locale.GERMANY, "%.1f LUFS", it), style = MaterialTheme.typography.labelMedium, color = dim) }
            }
            when (r.state) {
                AdjustShared.OPEN -> ScoreChip(r.score, AdjustShared.SURE)
                AdjustShared.TAKEN -> Text(if (r.auto) "übernommen" else "von Hand", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                else -> Text(if (silence) "nie kürzen" else "nie angleichen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            // übernehmen / ablehnen: nochmal tippen = wieder offen
            IconButton(onClick = {
                if (r.state == AdjustShared.TAKEN) AdjustShared.reopen(ctx, listOf(r.t.path), silence) else AdjustShared.acceptRows(ctx, listOf(r), silence)
            }, Modifier.size(40.dp)) {
                Icon(Icons.Filled.Check, if (r.state == AdjustShared.TAKEN) "Wieder offen" else "Übernehmen", tint = if (r.state == AdjustShared.TAKEN) ORANGE else dim)
            }
            IconButton(onClick = {
                if (rejected) AdjustShared.reopen(ctx, listOf(r.t.path), silence) else AdjustShared.reject(ctx, listOf(r.t.path), silence)
            }, Modifier.size(40.dp)) {
                Icon(Icons.Filled.Block, if (rejected) "Ablehnung aufheben" else (if (silence) "Nie kürzen" else "Nie angleichen"), tint = if (rejected) MaterialTheme.colorScheme.error else dim)
            }
            IconButton(onClick = onEdit, Modifier.size(40.dp)) { Icon(Icons.Filled.ContentCut, "Feinschnitt", tint = ORANGE) }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

/** „Anfang −2,4 s“ als antippbarer Knopf: öffnet genau diese Schnittstelle zum Anhören und Verschieben. */
@Composable
private fun CutChip(label: String, ms: Long, rejected: Boolean, onClick: () -> Unit) {
    val active = ms > 0 && !rejected
    Text(
        "$label " + if (ms > 0) "−" + aSecs(ms) else "–",
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (active) ORANGE.copy(alpha = 0.14f) else Color.Transparent).clickable { onClick() }.padding(horizontal = 6.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = if (active) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Anfang UND Ende eines Liedes zusammen ansehen, anhören und verschieben: je ein Ausschnitt des Lautstärke-Verlaufs,
 * „Weggeschnittenes anhören“ (mit 1 s Vor- bzw. Nachlauf), „Nachher anhören“, Verschieben in kleinen und großen Schritten.
 * „Übernehmen“ speichert genau die beiden gezeigten Stellen – nichts anderes.
 */
@Composable
private fun CutPointDialog(vm: MusicViewModel, t: Track, onClose: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val dur = t.durationMs.coerceAtLeast(1000L)
    val m = remember(t) { AdjustShared.of(t.path) }
    val raw = remember(t) { Trim.rawClip(t) }
    // jetzige Stellen: von Hand gesetzt, sonst der Vorschlag, sonst Liedanfang/-ende
    val s0 = (m?.s?.takeIf { it >= 0 } ?: raw?.first ?: 0L).coerceIn(0L, dur)
    val e0 = (m?.e?.takeIf { it >= 0 } ?: raw?.second ?: dur).coerceIn(0L, dur)
    var s by remember { mutableStateOf(s0) }
    var e by remember { mutableStateOf(e0) }
    var wave by remember { mutableStateOf<FloatArray?>(null) }
    val buckets = (dur / 50).toInt().coerceIn(400, 8000)
    LaunchedEffect(t) { wave = withContext(Dispatchers.IO) { AdjustShared.waveform(t.path, t.durationMs, buckets) } }
    DisposableEffect(Unit) { onDispose { vm.adjustStop() } }
    AlertDialog(
        onDismissRequest = { vm.adjustStop(); onClose() },
        title = { Text("Anfang & Ende · " + t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            ScrollPage(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CutSection(vm, t, wave, dur, true, s0, s) { s = it.coerceIn(0L, (e - 1000).coerceAtLeast(0L)) }
                HorizontalDivider()
                CutSection(vm, t, wave, dur, false, e0, e) { e = it.coerceIn((s + 1000).coerceAtMost(dur), dur) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.adjustStop()
                AdjustShared.setCuts(ctx, t, if (s < 50) -1L else s, if (e >= dur - 100) -1L else e); onClose()
            }) { Text("Übernehmen", color = ORANGE) }
        },
        dismissButton = { TextButton(onClick = { vm.adjustStop(); onClose() }) { Text("Abbrechen") } }
    )
}

/** Eine Seite (Anfang oder Ende): Ausschnitt um die Stelle, Regler, Schritte, Hörproben. */
@Composable
private fun CutSection(vm: MusicViewModel, t: Track, wave: FloatArray?, dur: Long, start: Boolean, initial: Long, pos: Long, set: (Long) -> Unit) {
    // sichtbarer Ausschnitt um die Stelle (mind. 8 s), fest – damit er beim Verschieben nicht springt
    val span = maxOf(8_000L, if (start) initial + 4_000L else dur - initial + 4_000L).coerceAtMost(dur)
    val winFrom = if (start) 0L else (dur - span).coerceAtLeast(0L)
    val winTo = (winFrom + span).coerceAtMost(dur)
    fun put(v: Long) = set(v.coerceIn(winFrom, winTo))
    Text(
        if (start) (if (pos > 0) "Anfang: weg 0,0 s bis ${aSecs(pos)}" else "Anfang: nichts weggeschnitten")
        else (if (pos < dur - 100) "Ende: weg ab ${aSecs(pos)} (${aSecs(dur - pos)})" else "Ende: nichts weggeschnitten"),
        style = MaterialTheme.typography.labelLarge, color = ORANGE
    )
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    // Grenze für Stille (rot gestrichelt) und „leise Töne gehören dazu“ (grau gestrichelt) in dB – wie am PC
    val thrDb = 20 * kotlin.math.log10(Store.silenceThr.coerceAtLeast(1) / 32768.0)
    fun levelAt(ms: Long): Double? = wave?.takeIf { it.isNotEmpty() }?.let { w -> w[(w.size * ms / dur).toInt().coerceIn(0, w.size - 1)] * 80.0 - 80.0 }
    Canvas(Modifier.fillMaxWidth().height(110.dp).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
        .pointerInput(winFrom, winTo) { detectTapGestures { o -> put(winFrom + ((winTo - winFrom) * (o.x / size.width).coerceIn(0f, 1f)).toLong()) } }) {
        val H = size.height
        fun yOf(d: Double): Float { val v = ((d + 80) / 80).coerceIn(0.0, 1.0).toFloat(); return (H - v * H) / 2 }
        fun dashed(y: Float, c: Color) { var x = 0f; while (x < size.width) { drawRect(c, Offset(x, y), Size(6f, 2f)); x += 12f } }
        for ((d, c) in listOf(thrDb to Color(0xFFE57373), (thrDb - 9.5) to Color(0xFFB0BEC5))) { val y = yOf(d); dashed(y, c); dashed(H - y, c) }
        val n = wave?.size ?: 0
        if (wave != null && n > 0) {
            val i0 = (n * winFrom / dur).toInt().coerceIn(0, n - 1)
            val i1 = (n * winTo / dur).toInt().coerceIn(i0 + 1, n)
            val cnt = i1 - i0
            val bw = size.width / cnt
            for (k in 0 until cnt) {
                val ms = dur * (i0 + k) / n
                val kept = if (start) ms >= pos else ms <= pos
                val h = (wave[i0 + k] * size.height).coerceAtLeast(1f)
                drawRect(if (kept) ORANGE else dim, Offset(k * bw, (size.height - h) / 2), Size(bw.coerceAtLeast(1f), h))
            }
        }
        val x = size.width * ((pos - winFrom).toFloat() / (winTo - winFrom).coerceAtLeast(1L))
        drawRect(Color.Red, Offset(x - 1f, 0f), Size(2f, size.height))
    }
    Text(
        if (wave == null) "Verlauf wird berechnet …"
        else "Pegel hier: " + (levelAt(pos)?.let { String.format(java.util.Locale.GERMANY, "%.0f dB", it) } ?: "–") +
            " · Stille unter " + String.format(java.util.Locale.GERMANY, "%.0f dB", thrDb) + " · Tippen = Stelle setzen",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Slider(pos.toFloat(), { put(it.toLong()) }, valueRange = winFrom.toFloat()..winTo.toFloat())
    Row(Modifier.horizontalScroll(rememberScrollState())) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
        TextButton(onClick = { put(pos - 1000) }) { Text("−1 s") }
        TextButton(onClick = { put(pos - 100) }) { Text("−0,1 s") }
        TextButton(onClick = { put(pos + 100) }) { Text("+0,1 s") }
        TextButton(onClick = { put(pos + 1000) }) { Text("+1 s") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
        TextButton(onClick = {
            if (start) vm.adjustPlayRaw(t, 0L, (pos + 1000).coerceAtMost(dur), 0.0)
            else vm.adjustPlayRaw(t, (pos - 1000).coerceAtLeast(0L), 0L, 0.0)
        }) { Text("Weggeschnittenes anhören") }
        TextButton(onClick = {
            if (start) vm.adjustPlayRaw(t, pos, (pos + 4000).coerceAtMost(dur), 0.0)
            else vm.adjustPlayRaw(t, (pos - 4000).coerceAtLeast(0L), pos.let { if (it >= dur - 100) 0L else it }, 0.0)
        }) { Text("Nachher anhören") }
        TextButton(onClick = { vm.adjustStop() }) { Text("Stopp") }
    }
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
            val t = Library.allTracks.firstOrNull { AdjustShared.key(it.path) == c.key }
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
            ScrollPage(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                Row(Modifier.horizontalScroll(rememberScrollState())) { // ohne-Balken: waagerecht/Sonderfall am Smartphone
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
                AdjustShared.setManual(ctx, t.path, ss, ee, gg, ok = true); onClose()
            }) { Text("Übernehmen", color = ORANGE) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.adjustStop(); AdjustShared.setManual(ctx, t.path, -1L, -1L, null, ok = false); onClose() }) { Text("Automatik") }
                TextButton(onClick = { vm.adjustStop(); onClose() }) { Text("Abbrechen") }
            }
        }
    )
}
