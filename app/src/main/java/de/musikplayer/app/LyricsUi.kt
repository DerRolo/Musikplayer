package de.musikplayer.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Ladezustand eines Songtexts. */
sealed class LyricsState {
    object Loading : LyricsState()
    object None : LyricsState()
    class Found(val data: LyricsData) : LyricsState()
}

/** Songtext zu [t] laden (erst Speicher, dann Datei/online). Wechselt das Lied, beginnt es neu – nie der alte Text. */
@Composable
fun rememberLyrics(t: Track?, retry: Int = 0): LyricsState {
    val ctx = LocalContext.current
    val st by produceState<LyricsState>(LyricsState.Loading, t?.path, t?.title, t?.artist, retry) {
        value = t?.let { Lyrics.peek(it) }?.let { LyricsState.Found(it) } ?: LyricsState.Loading
        if (t == null) { value = LyricsState.None; return@produceState }
        val d = Lyrics.load(ctx, t)
        value = if (d != null) LyricsState.Found(d) else LyricsState.None
    }
    return st
}

/** Aktuelle Stelle im ganzen Lied (ms), bildgenau nachgeführt – nur solange [active]. */
@Composable
private fun rememberLivePos(active: Boolean, pos: () -> Long): Long {
    var now by remember { mutableLongStateOf(pos()) }
    LaunchedEffect(active) {
        now = pos()
        while (active) { withFrameNanos { }; now = pos(); delay(60) }
    }
    return now
}

/**
 * Songtext zum Mitlesen: aktuelle Zeile groß und orange, gesungene gedämpft, die Liste läuft mit.
 * Antippen einer Zeile springt dorthin. Selbst gescrollt → 4 s Ruhe, dann folgt sie wieder.
 */
@Composable
fun LyricsView(
    state: LyricsState, playing: Boolean, pos: () -> Long, onSeek: (Long) -> Unit, modifier: Modifier = Modifier,
    big: Boolean = false, onRetry: (() -> Unit)? = null,
    offsetMs: Long = 0L, onOffset: ((Long) -> Unit)? = null
) {
    when (state) {
        LyricsState.Loading -> Box(modifier, contentAlignment = Alignment.Center) {
            Text("Songtext wird gesucht …", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LyricsState.None -> Box(modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Kein Songtext gefunden", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onRetry != null) TextButton(onClick = onRetry) { Text("Nochmal suchen", color = ORANGE) }
            }
        }
        is LyricsState.Found -> {
            val d = state.data
            val now = rememberLivePos(playing && d.synced, pos)
            val cur = d.indexAt(now)
            val list = rememberLazyListState()
            var touchedAt by remember { mutableLongStateOf(0L) }
            LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) touchedAt = System.currentTimeMillis() }
            LaunchedEffect(cur, d) {
                if (!d.synced || cur < 0) return@LaunchedEffect
                if (System.currentTimeMillis() - touchedAt < 4000) return@LaunchedEffect
                // aktuelle Zeile etwa ins obere Drittel
                val h = list.layoutInfo.viewportSize.height
                list.animateScrollToItem(cur, -(h / 3))
            }
            val size = if (big) 24.sp else 19.sp
            Box(modifier) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 24.dp, horizontal = 16.dp)) {
                itemsIndexed(d.lines) { i, l ->
                    val isCur = d.synced && i == cur
                    val past = d.synced && i < cur
                    val col by animateColorAsState(
                        when { isCur -> ORANGE; past -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f); else -> MaterialTheme.colorScheme.onSurface },
                        label = "lyric"
                    )
                    Text(
                        l.text.ifEmpty { "♪" }, color = col, fontSize = size, lineHeight = size * 1.3f,
                        fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                            .then(if (d.synced && l.ms >= 0) Modifier.clickable { touchedAt = 0L; onSeek(l.ms) } else Modifier)
                    )
                }
                item {
                    Text(
                        "Quelle: ${d.source}" + if (!d.synced) " · ohne Zeiten" else "",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                    Spacer(Modifier.height(40.dp))
                }
            }
            // Text zu schnell/zu langsam (andere Fassung des Liedes): in halben Sekunden nachstellen, wird je Lied gemerkt
            if (d.synced && onOffset != null) Row(
                Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { onOffset(offsetMs - 500) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("‹ früher") }
                Text(
                    if (offsetMs == 0L) "Zeit" else "%+.1f s".format(offsetMs / 1000.0).replace('.', ','),
                    style = MaterialTheme.typography.labelMedium, color = if (offsetMs == 0L) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE,
                    modifier = Modifier.clickable { onOffset(0L) }
                )
                TextButton(onClick = { onOffset(offsetMs + 500) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("später ›") }
            }
            }
        }
    }
}

/** Kleine Karte unter dem Player (wie bei Spotify): vorige, aktuelle, nächste Zeile – ⤢ öffnet den ganzen Text. */
@Composable
fun LyricsCard(state: LyricsState, playing: Boolean, pos: () -> Long, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val dark = Color(0xFF2A1600)
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(ORANGE).clickable(onClick = onExpand).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Songtext", Modifier.weight(1f), color = dark, fontWeight = FontWeight.Bold)
            Icon(Icons.Filled.OpenInFull, "Ganzer Songtext", tint = dark, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(8.dp))
        when (state) {
            LyricsState.Loading -> Text("Wird gesucht …", color = dark.copy(alpha = 0.7f))
            LyricsState.None -> Text("Kein Songtext gefunden", color = dark.copy(alpha = 0.7f))
            is LyricsState.Found -> {
                val d = state.data
                val now = rememberLivePos(playing && d.synced, pos)
                val cur = d.indexAt(now)
                val lines = if (d.synced) listOf(cur - 1, cur, cur + 1).map { d.lines.getOrNull(it)?.text }
                    else d.lines.filter { it.text.isNotEmpty() }.take(4).map { it.text }
                lines.forEachIndexed { i, s ->
                    val main = d.synced && i == 1
                    Text(
                        s?.ifEmpty { "♪" } ?: "", color = if (main || !d.synced) dark else dark.copy(alpha = 0.6f),
                        fontSize = if (main) 19.sp else 15.sp, fontWeight = if (main) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 2, modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/** Ganzer Songtext über dem Player (aus der Karte geöffnet). */
@Composable
fun LyricsFullScreen(
    state: LyricsState, title: String, artist: String, playing: Boolean, pos: () -> Long, onSeek: (Long) -> Unit, onClose: () -> Unit, onRetry: (() -> Unit)?,
    offsetMs: Long = 0L, onOffset: ((Long) -> Unit)? = null
) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(artist, style = MaterialTheme.typography.bodySmall, color = ORANGE, maxLines = 1)
            }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Schließen") }
        }
        LyricsView(state, playing, pos, onSeek, Modifier.fillMaxSize(), big = true, onRetry = onRetry, offsetMs = offsetMs, onOffset = onOffset)
    }
}

/** Vorschau für die Optionen: so sieht der große Player mit der gewählten Art aus (0 aus, 1 Cover, 2 Karte, 3 beides). */
@Composable
fun LyricsModePreview(mode: Int, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Column(
        modifier.width(120.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Cover-Feld: bei 1/3 mit Songtext (aktuelle Zeile orange)
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            if (mode == 1 || mode == 3) Column(Modifier.padding(6.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(4.dp).background(dim)); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).background(ORANGE)); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.9f).height(4.dp).background(ink.copy(alpha = 0.6f))); Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.6f).height(4.dp).background(ink.copy(alpha = 0.6f)))
            } else Text("♫", color = dim, fontSize = 28.sp)
        }
        Box(Modifier.fillMaxWidth(0.7f).height(5.dp).background(ink.copy(alpha = 0.7f)))
        Box(Modifier.fillMaxWidth().height(3.dp).background(dim))
        Text("⇄  ⏮  ⏯  ⏭  ↻", fontSize = 10.sp, color = ink, textAlign = TextAlign.Center)
        if (mode == 2 || mode == 3) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(ORANGE).padding(5.dp)) {
            Box(Modifier.fillMaxWidth(0.7f).height(3.dp).background(Color(0x992A1600))); Spacer(Modifier.height(3.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0xFF2A1600))); Spacer(Modifier.height(3.dp))
            Box(Modifier.fillMaxWidth(0.8f).height(3.dp).background(Color(0x992A1600)))
        }
    }
}

/** Namen der Arten (Optionen). */
val LYRICS_MODES = listOf("Aus", "Cover antippen", "Karte unter dem Player", "Beides")
