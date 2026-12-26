package de.musikplayer.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** „Rolo AI“ am PC: gleiche Mixe wie am Smartphone (RoloMix), aus der Bibliothek, die der PC gerade zeigt. */
object PcRolo {
    val creator: String get() = PhoneLink.profileName.trim().ifBlank { "Rolo" } + " AI"
    private var cacheKey: Any? = null
    @Volatile var weeklyCache: List<RoloMix.Mix>? = null
    @Volatile var weeklyKey: Pair<Long, Int>? = null
    private var cache: List<RoloMix.Item> = emptyList()

    @Synchronized fun items(lib: RLibrary): List<RoloMix.Item> {
        if (cacheKey === lib) return cache
        // aus dem Geschmacksprofil Ausgeschlossenes kommt in keinen Mix
        // Lange Stücke (über 20 min) kommen in keinen Mix
        cache = lib.tracks.filter { (it.rel.isBlank() || !Taste.isExcluded(it.rel)) && it.durationMs <= 1_200_000L }.map { t ->
            RoloMix.Item(t.rel.ifBlank { t.id.toString() }, t.title, t.artist, t.album, t.genres.ifEmpty { t.genre.split(" · ").filter { it.isNotBlank() } },
                t.added, t.plays, PcSoundFeels.of(t.rel, t.size), PcTags.termsOf(t.artist, t.album))
        }
        cacheKey = lib
        return cache
    }
    fun tracks(lib: RLibrary, m: RoloMix.Mix): List<RTrack> {
        val byKey = lib.tracks.associateBy { it.rel.ifBlank { it.id.toString() } }
        // „Passt hier nicht rein“ und Ausgeschlossenes weglassen
        return m.keys.filter { !Taste.isExcluded(it) && !Taste.notFit("rolo:${m.id}", it) }.mapNotNull { byKey[it] }
    }
    fun play(lib: RLibrary, m: RoloMix.Mix, index: Int = 0, shuffle: Boolean = false) {
        val l = tracks(lib, m).let { if (shuffle) it.shuffled() else it }
        if (l.isNotEmpty()) PhoneLink.playList(l.map { it.id }, index, "rolo:${m.id}")
    }
    /** Mix als Seite bekannt machen (wie eine Playlist) – auch für „Spielt aus …“ im Player. */
    fun register(m: RoloMix.Mix) { GenLists.put(GenList("rolo:${m.id}", creator, m.name, m.about) { lib -> tracks(lib, m) }) }

    /** „+“: als normale Playlist speichern (bleibt, wird synchronisiert). */
    fun save(lib: RLibrary, m: RoloMix.Mix) {
        val l = tracks(lib, m); if (l.isEmpty()) return
        PhoneLink.act("plSet", l.map { it.id }) { put("new", m.name) }
        PhoneLink.message = "„${m.name}“ zu deinen Playlists hinzugefügt"
    }
}

/** Leiste „Für dich · von Rolo AI“ (ohne Suchwort) bzw. passende Mixe zum Suchwort. */
@Composable
fun RoloStrip(lib: RLibrary, query: String) {
    val q = query.trim()
    val week = RoloMix.weekSeed()
    // Wochenmixe bleiben stehen (auch beim Sync); neu nur beim App-Start, neuer Woche oder nochmal „Start“
    val wKey = week to (if (lib.tracks.isEmpty()) -1 else Nav.startRefresh)
    val mixes by produceState(if (q.isEmpty() && PcRolo.weeklyKey == wKey) PcRolo.weeklyCache else null, if (q.isEmpty()) wKey else lib, q) {
        if (q.isEmpty() && PcRolo.weeklyKey == wKey && PcRolo.weeklyCache != null) { value = PcRolo.weeklyCache; return@produceState }
        val r = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            val x = try { val it = PcRolo.items(lib); if (q.isEmpty()) RoloMix.weekly(it, week) else RoloMix.forQuery(it, q, PcRolo.creator, week) } catch (e: Exception) { AppLog.e("Start", "Rolo-Mixe", e); emptyList() }
            if (q.isEmpty() && wKey.second >= 0 && x.isNotEmpty()) { PcRolo.weeklyCache = x; PcRolo.weeklyKey = wKey }
            x
        }
        value = r
    }
    val list = mixes.orEmpty()
    if (list.isEmpty()) return
    // als Seiten bekannt machen (wie Playlists) und für „Spielt aus …“
    remember(list) { list.forEach { PcRolo.register(it) }; 0 }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp), tint = ORANGE)
            Text(if (q.isEmpty()) "  Für dich · von ${PcRolo.creator}" else "  Von ${PcRolo.creator}", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        }
        ScrollRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { m ->
                val ctx = "rolo:${m.id}"
                val tr = remember(m.id) { PcRolo.tracks(lib, m) }
                Column(Modifier.width(170.dp).clickable { Nav.toGen(ctx) }) {
                    Box(Modifier.size(170.dp).clip(RoundedCornerShape(14.dp))) {
                        MixCover(m.name, m.name, tr, Modifier.fillMaxSize())
                        Row(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { PcRolo.save(lib, m) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Add, "Zur Bibliothek hinzufügen", tint = Color.White)
                            }
                            // läuft der Mix: Equalizer, Klick pausiert (wie bei Playlists)
                            ListPlayButton(ctx, 36.dp) { PcRolo.play(lib, m) }
                        }
                    }
                    Text("${m.keys.size} Lieder · ${PcRolo.creator}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = if (isNowCtx(ctx)) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** Mix öffnen: Abspielen, Zufall, zur Bibliothek, Liederliste (auch aus der Suche). */
@Composable
internal fun RoloMixDialog(lib: RLibrary, m: RoloMix.Mix, onClose: () -> Unit) {
    val tr = remember(m, lib) { PcRolo.tracks(lib, m) }
    AlertDialog(
        onDismissRequest = { onClose() },
        title = { Column { Text(m.name); Text("${PcRolo.creator} · ${m.about} · ${tr.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        text = {
            Column(Modifier.width(620.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { PcRolo.play(lib, m); onClose() }) { Icon(Icons.Filled.PlayArrow, null, tint = ORANGE); Text(" Abspielen", color = ORANGE) }
                    TextButton(onClick = { PcRolo.play(lib, m, shuffle = true); onClose() }) { Icon(Icons.Filled.Shuffle, null); Text(" Zufall") }
                    TextButton(onClick = { PcRolo.save(lib, m) }) { Icon(Icons.Filled.Add, null); Text(" Zur Bibliothek") }
                }
                HorizontalDivider()
                ScrollColumn(Modifier.heightIn(max = 480.dp)) {
                    itemsIndexed(tr, key = { _, t -> t.id }) { i, t ->
                        Row(Modifier.fillMaxWidth().clickable { PcRolo.play(lib, m, i); onClose() }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", Modifier.width(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onClose() }) { Text("Schließen") } }
    )
}

/** Ein Feld im Mix-Bild: Cover des Liedes, ohne Cover bleibt die Farbe darunter sichtbar. */
@Composable
private fun MixPic(id: Long, modifier: Modifier) {
    val b = rememberCover(id, 200)
    Box(modifier) { if (b != null) androidx.compose.foundation.Image(b, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
}
