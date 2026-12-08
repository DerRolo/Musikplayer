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
    private var cache: List<RoloMix.Item> = emptyList()

    @Synchronized fun items(lib: RLibrary): List<RoloMix.Item> {
        if (cacheKey === lib) return cache
        // aus dem Geschmacksprofil Ausgeschlossenes kommt in keinen Mix
        cache = lib.tracks.filter { it.rel.isBlank() || !Taste.isExcluded(it.rel) }.map { t ->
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
    val mixes by produceState<List<RoloMix.Mix>?>(null, lib, q, week) {
        value = withContext(Dispatchers.Default) { val it = PcRolo.items(lib); if (q.isEmpty()) RoloMix.weekly(it, week) else RoloMix.forQuery(it, q, PcRolo.creator, week) }
    }
    var open by remember { mutableStateOf<RoloMix.Mix?>(null) }
    val list = mixes.orEmpty()
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp), tint = ORANGE)
            Text(if (q.isEmpty()) "  Für dich · von ${PcRolo.creator}" else "  Von ${PcRolo.creator}", style = MaterialTheme.typography.titleSmall, color = ORANGE)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { m ->
                val hue = Math.floorMod(m.name.hashCode(), 360).toFloat()
                val c1 = Color.hsv(hue, 0.55f, 0.55f); val c2 = Color.hsv((hue + 40f) % 360f, 0.65f, 0.30f)
                // Bild: Cover von bis zu vier verschiedenen Alben aus dem Mix, darüber eine Farbe für den Namen
                val pics = remember(m, lib) { PcRolo.tracks(lib, m).distinctBy { it.artist.lowercase() + "|" + it.album.lowercase() }.take(4) }
                Column(Modifier.width(170.dp).clickable { open = m }) {
                    Box(Modifier.size(170.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(c1, c2)))) {
                        if (pics.size >= 4) Column(Modifier.fillMaxSize()) {
                            for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) MixPic(pics[r * 2 + c].id, Modifier.weight(1f).fillMaxHeight()) }
                        } else if (pics.isNotEmpty()) MixPic(pics[0].id, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c2.copy(alpha = 0.92f), c1.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
                        Text(m.name, Modifier.align(Alignment.TopStart).padding(12.dp), style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.align(Alignment.BottomEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable { PcRolo.save(lib, m) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Add, "Zur Bibliothek hinzufügen", tint = Color.White)
                            }
                            Box(Modifier.size(36.dp).clip(CircleShape).background(ORANGE).clickable { PcRolo.play(lib, m) }, contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black)
                            }
                        }
                    }
                    Text("${m.keys.size} Lieder · ${PcRolo.creator}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
    open?.let { m -> RoloMixDialog(lib, m) { open = null } }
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
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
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
