package de.musikplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * Vom Musikplayer erzeugte Liste (Rolo-AI-Mix, Mix für heute) – sieht aus und verhält sich wie eine Playlist:
 * eigene Seite mit Kopf, ▶, Zufall-Schalter, Liederliste mit allen Lied-Menüs, „Als Playlist speichern“.
 */
class GenList(val ctx: String, val by: String, val name: String, val about: String, val resolve: (RLibrary) -> List<RTrack>)

/** Alle in dieser Sitzung erzeugten Listen, über ihre Kennung („rolo:…“, „day:…“) auffindbar – auch aus dem Player („Spielt aus …“). */
object GenLists {
    private val map = ConcurrentHashMap<String, GenList>()
    fun put(g: GenList) { map[g.ctx] = g }
    fun get(ctx: String?): GenList? = ctx?.let { map[it] }
}

/** Läuft diese Liste gerade (gleiche Kennung)? */
fun isNowCtx(ctx: String): Boolean = ctx.isNotEmpty() && PhoneLink.state?.ctx == ctx

/** Bild eines Mixes: Farbe aus dem Namen, darauf bis zu vier Cover verschiedener Alben, darüber der Name. Überall gleich. */
@Composable
fun MixCover(seed: String, name: String, tracks: List<RTrack>, modifier: Modifier, showName: Boolean = true) {
    val hue = Math.floorMod(seed.hashCode(), 360).toFloat()
    // gleiche Helligkeit je Farbton (OKLCH) – weiße Schrift überall gut lesbar
    val c1 = Fein.mixBase(hue); val c2 = Fein.mixDeep(hue)
    val pics = remember(seed, tracks.size) { tracks.distinctBy { it.artist.lowercase() + "|" + it.album.lowercase() }.take(4) }
    Box(modifier.background(Brush.linearGradient(listOf(c1, c2)))) {
        if (pics.size >= 4) Column(Modifier.fillMaxSize()) {
            for (r in 0..1) Row(Modifier.weight(1f)) { for (c in 0..1) MixPic(pics[r * 2 + c].id, Modifier.weight(1f).fillMaxHeight()) }
        } else if (pics.isNotEmpty()) MixPic(pics[0].id, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c2.copy(alpha = 0.92f), c1.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
        if (showName) Text(name, Modifier.align(Alignment.TopStart).padding(12.dp), style = MaterialTheme.typography.titleMedium, color = Color.White,
            fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MixPic(id: Long, modifier: Modifier) {
    val b = rememberCover(id, 200)
    Box(modifier) { if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** Runder ▶ einer Liste – läuft sie gerade: Equalizer, Klick pausiert/setzt fort. Überall gleich (Kacheln, Mixe, Startseite). */
@Composable
fun ListPlayButton(ctx: String, size: Dp, modifier: Modifier = Modifier, start: () -> Unit) {
    val now = isNowCtx(ctx)
    Box(modifier.size(size).clip(CircleShape).background(ORANGE).clickable { if (now) PhoneLink.togglePlay() else start() }, contentAlignment = Alignment.Center) {
        if (now && PhoneLink.state?.playing == true) RealEq(Color.Black, Modifier.size(size * 0.45f))
        else Icon(Icons.Filled.PlayArrow, "Abspielen", tint = Color.Black, modifier = Modifier.size(size * 0.6f))
    }
}

/** Seite einer erzeugten Liste – aufgebaut wie eine Playlist (Kopf, ▶, Zufall, Liederliste). */
@Composable
fun GenListPage(lib: RLibrary, ctx: String, onBack: () -> Unit) {
    val g = GenLists.get(ctx)
    if (g == null) { androidx.compose.runtime.LaunchedEffect(ctx) { onBack() }; return }
    val tracks = remember(ctx, lib) { g.resolve(lib) }
    val cur = PhoneLink.state?.track?.id
    var save by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Text("‹ Zurück") }
        BigHeader(g.name, "${g.by} · ${g.about} · ${tracks.size} Songs", { MixCover(ctx, g.name, tracks, it, showName = false) }, tracks, ctx) {
            TextButton(onClick = { save = true }) { Icon(Icons.Filled.Add, null); Text("  Als Playlist speichern") }
        }
        TrackTable(tracks, cur, Modifier.fillMaxSize()) { l, i -> play(l, i, ctx) }
    }
    if (save) NameDialog("Als Playlist speichern", g.name, "Speichern", { save = false }) { n ->
        save = false
        PhoneLink.addToPlaylists(tracks.map { it.id }, emptyList(), n)
    }
}
