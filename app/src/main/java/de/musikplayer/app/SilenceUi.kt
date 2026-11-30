@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.musikplayer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TimerOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * „Stille prüfen“: Lieder, bei denen „Stille überspringen“ am Anfang/Ende etwas weglässt. Je Lied: wie viel (Balken),
 * Vorher/Nachher anhören, und entscheiden: ✂ Datei zuschneiden (MP3, Original in den Papierkorb) · ✓ so lassen
 * (App überspringt weiter) · ⊘ nie kürzen. Ansichten wie überall: Einzeln (Karten) oder Liste; sortierbar.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SilencePage(vm: MusicViewModel, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.startTrimSync(force = true) }
    var view by rememberSaveable { mutableIntStateOf(1) } // 0 Einzeln, 1 Liste
    var showAll by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val sort = rememberSortChoice(vm, "silence", listOf(true, true, true, false))
    val sorts = listOf(
        SortOpt("Meiste Stille", Icons.Filled.ContentCut), SortOpt("Am Anfang", Icons.Filled.SkipPrevious),
        SortOpt("Am Ende", Icons.Filled.SkipNext), SortOpt("Name", Icons.Filled.Timer)
    )
    val all = remember(vm.tracks, vm.silenceTick) { vm.silenceCandidates() }
    val open = all.filter { it.first.path !in Store.silenceOk }
    val list = remember(all, showAll, sort.index, sort.desc, vm.silenceTick) {
        val base = if (showAll) all else all.filter { it.first.path !in Store.silenceOk }
        fun head(x: Pair<Track, Pair<Long, Long>>) = x.second.first
        fun tail(x: Pair<Track, Pair<Long, Long>>) = x.first.durationMs - x.second.second
        val asc = when (sort.index) {
            0 -> base.sortedBy { head(it) + tail(it) }
            1 -> base.sortedBy { head(it) }
            2 -> base.sortedBy { tail(it) }
            else -> base.sortedByDescending { it.first.sortKey }
        }
        sort.apply(asc)
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Stille prüfen", onBack, info = SILENCE_REVIEW_INFO) {
            ViewToggle(listOf(VIEW_SINGLE, VIEW_LIST), view) { view = it }
        }
        vm.trimProgress?.let { (d, n) ->
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Untersuche $d von $n", style = MaterialTheme.typography.labelSmall, color = ORANGE)
                LinearProgressIndicator(progress = { d.toFloat() / maxOf(1, n) }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
            }
        }
        ListToolbar("${open.size} offen · ${all.size} mit Stille", sort = { SortMenu(sorts, sort) }) {
            FilterChip(selected = showAll, onClick = { showAll = !showAll }, label = { Text("Alle") })
        }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Check, null, Modifier.size(48.dp), tint = ORANGE)
                    Text(if (vm.trimProgress != null) "Wird untersucht …" else "Nichts mehr zu prüfen", Modifier.padding(top = 8.dp))
                }
            }
            return@Column
        }
        if (view == 0) {
            val pager = rememberPagerState { list.size }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { list[it].first.path }) { page ->
                val (t, clip) = list[page]
                SilenceCard(vm, t, clip)
            }
        } else ScrollColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(list, key = { it.first.path }) { (t, clip) -> SilenceRow(vm, t, clip) }
        }
    }
}

private const val SILENCE_REVIEW_INFO =
    "Hier stehen Lieder, bei denen „Stille überspringen“ am Anfang oder Ende etwas weglässt. Der Balken zeigt wie viel (grau = wird übersprungen).\n\n" +
        "▶ Vorher / ▶ Nachher: Anfang anhören – mit „Ende“ die letzten Sekunden.\n\n" +
        "✂ Zuschneiden: Die Datei wird wirklich gekürzt (verlustfrei, nur MP3). Das Original kommt in den Papierkorb (30 Tage).\n" +
        "✓ So lassen: Datei bleibt, die App überspringt weiter.\n" +
        "⊘ Nie kürzen: Dieses Lied immer ganz spielen.\n\n" +
        "„Alle“ zeigt auch schon geprüfte Lieder."

/** Balken: ganze Länge, grau = wird übersprungen (vorn/hinten), orange = bleibt. */
@Composable
private fun CutBar(t: Track, clip: Pair<Long, Long>, modifier: Modifier = Modifier) {
    val keep = ORANGE
    val cut = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(modifier.height(10.dp)) {
        val d = maxOf(1L, t.durationMs).toFloat()
        val a = size.width * clip.first / d
        val b = size.width * clip.second / d
        val r = CornerRadius(size.height / 2)
        drawRoundRect(cut, size = size, cornerRadius = r)
        drawRoundRect(keep, topLeft = Offset(a, 0f), size = Size((b - a).coerceAtLeast(2f), size.height), cornerRadius = r)
    }
}

/** „−14,2 s“ – oder leer, wenn nichts wegfällt. */
private fun minus(ms: Long): String = if (ms < 100) "" else "−" + if (ms < 60_000) "%.1f s".format(ms / 1000.0) else formatDuration(ms)

@Composable
private fun SilenceRow(vm: MusicViewModel, t: Track, clip: Pair<Long, Long>) {
    val head = clip.first; val tail = t.durationMs - clip.second
    val done = t.path in Store.silenceOk
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(listOf(t), t.title, Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)), sizePx = 128)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(
                    t.artist + "  ·  " + formatDuration(t.durationMs) + " → " + formatDuration(clip.second - clip.first),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (done) Icon(if (t.path in Store.trimOff) Icons.Filled.TimerOff else Icons.Filled.Check, null, Modifier.size(18.dp), tint = ORANGE)
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(minus(head), Modifier.width(52.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CutBar(t, clip, Modifier.weight(1f))
            Text(minus(tail), Modifier.width(52.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // anhören: Anfang vorher/nachher
            IconButton(onClick = { vm.silencePreview(t, before = true, atEnd = false) }) { Icon(Icons.Filled.PlayArrow, "Vorher anhören", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("vorher", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = { vm.silencePreview(t, before = false, atEnd = false) }) { Icon(Icons.Filled.PlayArrow, "Nachher anhören", tint = ORANGE) }
            Text("nachher", style = MaterialTheme.typography.labelSmall, color = ORANGE)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.silenceCrop(t) }, enabled = AudioCut.canCut(t.path)) { Icon(Icons.Filled.ContentCut, "Zuschneiden", tint = if (AudioCut.canCut(t.path)) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)) }
            IconButton(onClick = { vm.silenceKeep(t) }) { Icon(Icons.Filled.Check, "So lassen") }
            IconButton(onClick = { vm.silenceNever(t) }) { Icon(Icons.Filled.Block, "Nie kürzen", tint = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun SilenceCard(vm: MusicViewModel, t: Track, clip: Pair<Long, Long>) {
    val head = clip.first; val tail = t.durationMs - clip.second
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Cover(listOf(t), t.title, Modifier.size(170.dp).clip(RoundedCornerShape(16.dp)))
        Text(t.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(t.artist, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // vorher → nachher, Balken mit den wegfallenden Stücken
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatDuration(t.durationMs), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("  →  ", style = MaterialTheme.typography.titleMedium)
            Text(formatDuration(clip.second - clip.first), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ORANGE)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(minus(head), Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
            CutBar(t, clip, Modifier.weight(1f))
            Text(minus(tail), Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
        }
        // anhören: Anfang und Ende, je vorher/nachher
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ListenPair("Anfang", { vm.silencePreview(t, true, false) }, { vm.silencePreview(t, false, false) }, enabled = head >= 100)
            ListenPair("Ende", { vm.silencePreview(t, true, true) }, { vm.silencePreview(t, false, true) }, enabled = tail >= 100)
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = { vm.silenceCrop(t) }, enabled = AudioCut.canCut(t.path), modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ORANGE)
        ) { Icon(Icons.Filled.ContentCut, null, Modifier.size(20.dp)); Text(if (AudioCut.canCut(t.path)) "  Zuschneiden" else "  Zuschneiden (nur MP3)") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.silenceKeep(t) }, Modifier.weight(1f)) { Icon(Icons.Filled.Check, null, Modifier.size(20.dp)); Text("  So lassen") }
            OutlinedButton(
                onClick = { vm.silenceNever(t) }, Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Icon(Icons.Filled.Block, null, Modifier.size(20.dp)); Text("  Nie kürzen") }
        }
    }
}

/** Zwei kleine Knöpfe „▶ vorher“ / „▶ nachher“ unter einer Überschrift. */
@Composable
private fun ListenPair(title: String, before: () -> Unit, after: () -> Unit, enabled: Boolean) {
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = before, enabled = enabled) { Icon(Icons.Filled.PlayArrow, "$title vorher") }
            Text("vorher", style = MaterialTheme.typography.labelSmall)
            IconButton(onClick = after, enabled = enabled) { Icon(Icons.Filled.PlayArrow, "$title nachher", tint = if (enabled) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("nachher", style = MaterialTheme.typography.labelSmall, color = ORANGE)
        }
    }
}
