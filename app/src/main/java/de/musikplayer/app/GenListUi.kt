package de.musikplayer.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * Vom Musikplayer erzeugte Liste (Rolo-AI-Mix, Mix für heute) – sieht aus und verhält sich wie eine Playlist:
 * eigene Seite, Abspielen, Zufall-Schalter, Lieder antippen, Lied-Menüs, „Als Playlist speichern“.
 */
class GenList(val ctx: String, val by: String, val name: String, val about: String, val resolve: () -> List<Track>)

/** Alle in dieser Sitzung erzeugten Listen, über ihre Kennung („rolo:…“, „day:…“) auffindbar – auch aus dem Player („Spielt aus …“). */
object GenLists {
    private val map = ConcurrentHashMap<String, GenList>()
    fun put(g: GenList) { map[g.ctx] = g }
    fun get(ctx: String?): GenList? = ctx?.let { map[it] }
}

/** Bild eines Mixes: Farbe aus dem Namen, darauf bis zu vier Cover verschiedener Alben, darüber der Name. Überall gleich. */
@Composable
fun MixCover(seed: String, name: String, tracks: List<Track>, modifier: Modifier, showName: Boolean = true) {
    val hue = Math.floorMod(seed.hashCode(), 360).toFloat()
    // gleiche Helligkeit je Farbton (OKLCH) – weiße Schrift überall gut lesbar
    val c1 = Fein.mixBase(hue); val c2 = Fein.mixDeep(hue)
    val pics = remember(seed, tracks.size) { tracks.distinctBy { Names.fold(it.artist) + "|" + Names.fold(it.albumName) }.take(4) }
    Box(modifier.background(Brush.linearGradient(listOf(c1, c2)))) {
        if (pics.size >= 4) Column(Modifier.fillMaxSize()) {
            for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) Cover(listOf(pics[r * 2 + c]), name, Modifier.weight(1f).fillMaxHeight(), 200) }
        } else if (pics.isNotEmpty()) Cover(listOf(pics[0]), name, Modifier.fillMaxSize(), 300)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c2.copy(alpha = 0.92f), c1.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
        if (showName) Text(name, Modifier.align(Alignment.TopStart).padding(10.dp), style = MaterialTheme.typography.titleMedium, color = Color.White,
            fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

/** Runder Abspielknopf einer Liste – läuft sie gerade: Equalizer, Tippen pausiert/setzt fort. Überall gleich. */
@Composable
fun ListPlayButton(vm: MusicViewModel, ctx: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, start: () -> Unit) {
    val now = ctx.isNotEmpty() && vm.playingContext == ctx
    Box(modifier.size(size).clip(CircleShape).background(ORANGE).clickable { if (now) vm.togglePlay() else start() }, contentAlignment = Alignment.Center) {
        if (now && vm.isPlaying) MiniEq(Color.Black, Modifier.size(size * 0.5f)) else Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black)
    }
}

/** Seite einer erzeugten Liste – aufgebaut wie die Seite eines Songradios bzw. einer Playlist. */
@Composable
fun GenListPage(vm: MusicViewModel, actions: TrackActions, sel: Selection, ctx: String, onBack: () -> Unit) {
    BackHandler { onBack() }
    val g = GenLists.get(ctx)
    if (g == null) { androidx.compose.runtime.LaunchedEffect(ctx) { onBack() }; return }
    val tracks = remember(ctx, vm.tracks) { g.resolve() }
    var save by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Zurück") }
            Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TrackListBody(vm, tracks, ctx, actions, sel, header = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MixCover(ctx, g.name, tracks, Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)), showName = false)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(14.dp), tint = ORANGE)
                            Text("  " + g.by, style = MaterialTheme.typography.labelMedium, color = ORANGE)
                        }
                        Text(g.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${g.about} · ${tracks.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ListPlayButton(vm, ctx, 48.dp) { vm.playContext(tracks, ctx) }
                    ShuffleToggle(vm, ctx)
                    OutlinedButton(onClick = { save = true }) { Icon(Icons.Filled.Add, null); Text("  Als Playlist") }
                }
            }
        })
    }
    if (save) {
        var name by remember { mutableStateOf(g.name) }
        AlertDialog(
            onDismissRequest = { save = false },
            title = { Text("Als Playlist speichern") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { vm.createPlaylist(name.trim(), tracks); vm.message = "Playlist „${name.trim()}“ angelegt"; save = false }, enabled = name.isNotBlank()) { Text("Speichern", color = ORANGE) } },
            dismissButton = { TextButton(onClick = { save = false }) { Text("Abbrechen") } }
        )
    }
}
