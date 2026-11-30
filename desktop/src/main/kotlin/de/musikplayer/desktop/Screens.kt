@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package de.musikplayer.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import org.jetbrains.skia.Image as SkiaImage

// ---------- Cover ----------

private val coverCache = ConcurrentHashMap<String, ImageBitmap>()
private val coverMissing = ConcurrentHashMap.newKeySet<String>()

/** Cover eines Handy-Lieds (zwischengespeichert); null, solange es lädt oder keins gibt. */
@Composable
fun rememberCover(id: Long?, px: Int): ImageBitmap? {
    val key = "$id:$px:${if (Local.on) "pc" else PhoneLink.address}"
    val img by produceState(coverCache[key], key) {
        // Wichtig: bei jedem Liedwechsel neu ansetzen – sonst bleibt das Bild des vorigen Liedes stehen
        value = coverCache[key]
        if (id == null || value != null || key in coverMissing) return@produceState
        // ohne Handy: Cover aus der Datei bzw. cover.jpg/folder.jpg daneben
        if (Local.on) { value = withContext(Dispatchers.IO) { LocalCovers.load(id, px) }?.also { coverCache[key] = it }; if (value == null) coverMissing.add(key); return@produceState }
        val url = PhoneLink.coverUrl(id, px) ?: return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 3000; c.readTimeout = 6000
                try {
                    when (c.responseCode) {
                        200 -> SkiaImage.makeFromEncoded(c.inputStream.use { it.readBytes() }).toComposeImageBitmap().also { coverCache[key] = it }
                        404 -> { coverMissing.add(key); null } // Lied hat kein Cover
                        else -> null                           // kurz nicht erreichbar: beim nächsten Mal nochmal
                    }
                } finally { c.disconnect() }
            } catch (e: Exception) { null }
        }
    }
    return if (id == null) null else img
}

@Composable
fun Cover(id: Long?, sizeDp: Int) {
    val img = rememberCover(id, if (sizeDp > 120) 600 else 160)
    Box(
        Modifier.size(sizeDp.dp).clip(RoundedCornerShape(if (sizeDp > 120) 12.dp else 6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val b = img
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.MusicNote, null, Modifier.size((sizeDp / 2).dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NotConnected() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(460.dp)) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(PhoneLink.status, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Auf dem Handy: Optionen → Meine Geräte → „Für meine Geräte erreichbar“ einschalten. " +
                    "PC und Handy müssen im selben Netz sein (Kabel und WLAN am selben Router geht).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun TrackRow(t: RTrack, active: Boolean, highlight: Boolean = false, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    if (addTo) AddToPlaylistDialog(listOf(t)) { addTo = false }
    Row(
        Modifier.fillMaxWidth().then(if (highlight) Modifier.background(ORANGE.copy(alpha = 0.18f)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(t.id, 40)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) ORANGE else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
            Text(
                listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(fmt(t.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Aktionsmenü wie am Handy
        androidx.compose.foundation.layout.Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Aktionsmenü") }
            TrackMenu(menu, { menu = false }, t) { addTo = true }
        }
    }
}

/** Eine Liste abspielen: höchstens 1000 Lieder rund um das angeklickte schicken. */
internal fun play(list: List<RTrack>, index: Int) {
    if (list.isEmpty()) return
    val from = (index - 200).coerceAtLeast(0)
    val to = (from + 1000).coerceAtMost(list.size)
    PhoneLink.playList(list.subList(from, to).map { it.id }, index - from)
}

// ---------- Läuft gerade ----------

@Composable
fun NowPage() {
    val s = PhoneLink.state
    if (!PhoneLink.ready || s == null) { NotConnected(); return }
    val t = s.track
    Row(Modifier.fillMaxSize().padding(24.dp)) {
        Column(Modifier.width(360.dp)) {
            Cover(t?.id, 340)
            Spacer(Modifier.height(16.dp))
            Text(t?.title ?: "Nichts läuft", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t?.artist ?: "", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!t?.album.isNullOrBlank()) Text(t?.album ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Text(
                if (PhoneLink.outputIsPc) "Spielt auf diesem PC · Musik kommt vom Handy" else "Spielt auf: ${if (s.out == "phone") s.name else s.outName}",
                style = MaterialTheme.typography.bodySmall, color = ORANGE
            )
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text("Warteschlange", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            if (s.queue.isEmpty()) Text("Leer. Wähle in der Bibliothek ein Lied.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            ScrollColumn(Modifier.fillMaxSize()) {
                itemsIndexed(s.queue) { i, q -> TrackRow(q, i == 0) { if (i > 0) PhoneLink.jump(i) } }
            }
        }
    }
}

// ---------- Bibliothek ----------

@Composable
fun LibraryPage() {
    if (!PhoneLink.ready) { NotConnected(); return }
    // Interpretenordner (z. B. Interpret im Player angeklickt)
    val openArtist = Nav.artist
    if (openArtist != null) { ArtistFolder(openArtist); return }
    val lib = PhoneLink.library
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(0) }
    var mode by remember { mutableStateOf(0) } // 0 Titel, 1 Interpreten
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var highlight by remember { mutableStateOf<Long?>(null) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                query, { query = it }, Modifier.weight(1f), singleLine = true,
                placeholder = { Text("Titel, Interpret oder Album suchen") }, leadingIcon = { Icon(Icons.Filled.Search, null) }
            )
            Spacer(Modifier.width(8.dp))
            EditToggle()
            IconButton(onClick = { PhoneLink.loadLibrary() }) { Icon(Icons.Filled.Refresh, "Neu laden") }
        }
        if (lib == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }
        // ohne Handy und ohne Musikordner: sagen, wo man ihn wählt
        if (Local.on && lib.tracks.isEmpty()) {
            Text(
                if (PcLibrary.scanning) "Musikordner wird eingelesen …" else "Ohne Handy spielt der PC die Musik aus seinem Musikordner – wähle ihn unter „Abgleich“.",
                Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }
        val q = query.trim().lowercase()
        val list = remember(lib, q, sort) {
            val f = if (q.isEmpty()) lib.tracks else lib.tracks.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) || it.album.lowercase().contains(q)
            }
            when (sort) {
                1 -> f.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
                2 -> f.sortedWith(compareBy({ it.album.lowercase() }, { it.title.lowercase() }))
                3 -> f.sortedByDescending { it.plays }
                4 -> f.sortedByDescending { it.added }
                else -> f.sortedBy { it.title.lowercase() }
            }
        }
        // Titel im Player angeklickt: Lied in der Liste zeigen und kurz markieren
        LaunchedEffect(Nav.locate, list, mode) {
            val id = Nav.locate ?: return@LaunchedEffect
            if (mode != 0 || query.isNotEmpty()) { mode = 0; query = ""; return@LaunchedEffect }
            val i = list.indexOfFirst { it.id == id }
            Nav.locate = null
            if (i >= 0) { listState.scrollToItem((i - 3).coerceAtLeast(0)); highlight = id; kotlinx.coroutines.delay(2500); highlight = null }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Titel", "Interpreten").forEachIndexed { i, l -> FilterChip(mode == i, { mode = i }, { Text(l) }) }
        }
        if (mode == 1) { ArtistsList(lib, q); return@Column }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Titel", "Interpret", "Album", "Meistgehört", "Neu").forEachIndexed { i, l -> FilterChip(sort == i, { sort = i }, { Text(l) }) }
            Spacer(Modifier.weight(1f))
            Text("${list.size} Lieder", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = { play(list, 0) }, enabled = list.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Alle abspielen", tint = ORANGE) }
            IconButton(onClick = { if (list.isNotEmpty()) play(list.shuffled(), 0) }, enabled = list.isNotEmpty()) { Icon(Icons.Filled.Shuffle, "Zufällig abspielen", tint = ORANGE) }
        }
        val cur = PhoneLink.state?.track?.id
        ScrollColumn(Modifier.fillMaxSize(), state = listState) {
            itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TrackRow(t, t.id == cur, t.id == highlight) { play(list, i) } }
        }
    }
}

// ---------- Playlists ----------

@Composable
fun PlaylistsPage() {
    if (!PhoneLink.ready) { NotConnected(); return }
    val lib = PhoneLink.library ?: run { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    var sel by remember { mutableStateOf(lib.playlists.firstOrNull()?.id) }
    // „Ähnlich wie <Playlist>“ im Player angeklickt: diese Playlist öffnen
    LaunchedEffect(Nav.playlist) { Nav.playlist?.let { sel = it; Nav.playlist = null } }
    Row(Modifier.fillMaxSize()) {
        ScrollColumn(Modifier.width(280.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surface)) {
            itemsIndexed(lib.playlists) { _, p ->
                Column(
                    Modifier.fillMaxWidth().clickable { sel = p.id }
                        .background(if (p.id == sel) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (p.id == sel) ORANGE else MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${p.trackIds.size} " + (if (p.audio) "Teile · Hörbuch" else "Lieder"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        val p = lib.playlists.firstOrNull { it.id == sel }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            if (p == null) { Text("Keine Playlists auf dem Handy.", Modifier.padding(24.dp)); return@Column }
            val tracks = remember(p, lib) { p.trackIds.mapNotNull { lib.byId[it] } }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { play(tracks, 0) }, enabled = tracks.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, "Abspielen", tint = ORANGE) }
                IconButton(onClick = { play(tracks.shuffled(), 0) }, enabled = tracks.isNotEmpty()) { Icon(Icons.Filled.Shuffle, "Zufällig", tint = ORANGE) }
            }
            val cur = PhoneLink.state?.track?.id
            ScrollColumn(Modifier.fillMaxSize()) {
                itemsIndexed(tracks) { i, t -> TrackRow(t, t.id == cur) { play(tracks, i) } }
            }
        }
    }
}

// ---------- Optionen ----------

@Composable
fun SettingsPage(onPair: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(Prefs.pcName) }
    var phones by remember { mutableStateOf(Prefs.phones) }
    var active by remember { mutableStateOf(Prefs.activePhone) }
    var auto by remember { mutableStateOf(Prefs.autoUpdate) }
    var remove by remember { mutableStateOf<Phone?>(null) }
    LaunchedEffect(Pairing.paired) { phones = Prefs.phones; active = Prefs.activePhone }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Optionen", style = MaterialTheme.typography.headlineSmall)

        Text("Dieser PC", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it }, label = { Text("Name, den das Handy anzeigt") }, singleLine = true, modifier = Modifier.width(360.dp))
            TextButton(onClick = { Prefs.pcName = name.trim().ifBlank { Prefs.pcName }; Prefs.save() }, enabled = name.trim() != Prefs.pcName) { Text("Speichern") }
        }
        Text(
            "Der neue Name erscheint auf dem Handy nach dem nächsten Koppeln.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()
        Text("Bearbeiten", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.Switch(Edit.on, { Edit.set(it) })
            Text("Am PC bearbeiten (Handy muss verbunden sein)")
            InfoButton("Bearbeiten am PC", "Ist der Schalter an und das Handy verbunden, kannst du am PC Namen übernehmen, Interpret, Album, Genres und Cover ändern, Herz setzen und sperren – über ⋮ an jedem Lied oder durch Anklicken im großen Player.\n\nAusgeführt wird alles am Handy, genau wie dort. Geänderte Dateien kommen per Syncthing bzw. Abgleich auf den PC. Im Jam ist Bearbeiten gesperrt.")
        }
        HorizontalDivider()
        DesignSection()

        HorizontalDivider()
        LyricsSection()

        HorizontalDivider()
        Text("Gekoppelte Handys", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        if (phones.isEmpty()) Text("Noch keins.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (p in phones) Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = p.id == active, onClick = { Prefs.activePhone = p.id; Prefs.save(); active = p.id; PhoneLink.reset() })
            Column(Modifier.weight(1f)) {
                Text(p.name)
                Text(
                    "Adressen: " + p.addrs.joinToString(", ") { if (PhoneLink.isTailscale(it)) "$it (Tailscale)" else it },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { remove = p }) { Icon(Icons.Filled.Delete, "Entfernen") }
        }
        OutlinedButton(onClick = onPair) { Text("Handy koppeln") }

        HorizontalDivider()
        Text("App-Update", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        Text("Installiert: Version ${BuildInfo.VERSION} (Build ${BuildInfo.BUILD})")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Beim Start nach Updates suchen", Modifier.weight(1f))
            Switch(auto, { auto = it; Prefs.autoUpdate = it; Prefs.save() })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { scope.launch { Updater.check(manual = true) } }, enabled = Updater.progress < 0f) { Text("Jetzt suchen") }
            Updater.available?.let { rel ->
                PrimaryButton("Version ${rel.name} installieren", { scope.launch { Updater.install(rel) } }, enabled = Updater.progress < 0f)
            }
        }
        if (Updater.progress >= 0f) LinearProgressIndicator(progress = { Updater.progress }, modifier = Modifier.width(360.dp))
        Updater.status?.let { Text(it, color = ORANGE) }

        HorizontalDivider()
        MusicFolders()

        HorizontalDivider()
        TailscaleSection()

        HorizontalDivider()
        Text("Hinweise", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        Text(
            "• Windows fragt beim ersten Koppeln, ob der Musikplayer ins Netz darf: „Zulassen“ (private Netzwerke) wählen.\n" +
                "• Das Handy muss an sein und „Für meine Geräte erreichbar“ eingeschaltet haben. Die App muss dort nicht offen sein.\n" +
                "• Die Musik bleibt auf dem Handy und wird zum PC gestreamt.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    remove?.let { p ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("${p.name} entfernen?") },
            text = { Text("Der PC verbindet sich dann nicht mehr mit diesem Handy. Auf dem Handy kannst du den PC unter Meine Geräte ebenfalls entkoppeln.") },
            confirmButton = { TextButton(onClick = { Prefs.removePhone(p.id); phones = Prefs.phones; active = Prefs.activePhone; PhoneLink.reset(); remove = null }) { Text("Entfernen") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Abbrechen") } }
        )
    }
}

// ---------- Koppeln ----------

@Composable
fun PairDialog(onClose: () -> Unit) {
    DisposableEffect(Unit) {
        Pairing.open()
        onDispose { Pairing.close() }
    }
    val text = remember(Pairing.secret) { Pairing.qrText() }
    val matrix = remember(text) { try { Pairing.qrMatrix(text) } catch (e: Exception) { null } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (Pairing.paired != null) "Gekoppelt" else "Handy koppeln") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val done = Pairing.paired
                if (done != null) {
                    Text("Fertig: $done ist mit diesem PC gekoppelt. Unten siehst du gleich, was auf dem Handy läuft.")
                    return@Column
                }
                Text("Auf dem Handy: Musikplayer → Optionen → Meine Geräte → „PC koppeln“ und diesen Code scannen.")
                if (matrix != null) Canvas(Modifier.size(260.dp).background(Color.White).padding(8.dp)) {
                    val cell = size.width / matrix.width
                    for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
                        if (matrix.get(x, y)) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
                val addrs = PhoneLink.myAddresses()
                Text(
                    "Ohne Kamera: „Code eingeben“ und\nAdresse: ${addrs.firstOrNull() ?: "?"}    Code: ${Pairing.secret}",
                    style = MaterialTheme.typography.titleSmall
                )
                if (addrs.size > 1) Text(
                    "Andere Adressen dieses PCs: " + addrs.drop(1).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "PC und Handy müssen im selben Netz sein. Fragt Windows nach dem Netzwerkzugriff: „Zulassen“.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Pairing.error?.let { Text(it, color = ORANGE) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(if (Pairing.paired != null) "Fertig" else "Schließen") } }
    )
}

// ---------- Unterwegs (Tailscale) ----------

/** Status und Anleitung: Tailscale verbindet PC und Handy über das Internet, als wären sie im selben Netz. */
@Composable
private fun TailscaleSection() {
    val mine = remember { PhoneLink.myAddresses().firstOrNull { PhoneLink.isTailscale(it) } }
    val phoneHasTs = PhoneLink.phone()?.addrs?.any { PhoneLink.isTailscale(it) } == true
    Text("Unterwegs (Tailscale)", style = MaterialTheme.typography.titleMedium, color = ORANGE)
    Text(
        when {
            PhoneLink.viaTailscale -> "Gerade über Tailscale verbunden ($mine). Musik wird über das Internet gestreamt."
            mine != null && phoneHasTs -> "Tailscale ist auf diesem PC an ($mine) und das Handy kennt es auch. Unterwegs verbindet sich die App automatisch."
            mine != null -> "Tailscale ist auf diesem PC an ($mine). Auf dem Handy fehlt es noch (oder es war dort noch nie an)."
            else -> "Tailscale ist auf diesem PC nicht an. Ohne Tailscale klappt es nur im selben Netz."
        }
    )
    Text(
        "So geht's (einmalig, kostenlos für private Nutzung):\n" +
            "1. Tailscale auf dem PC und auf dem Handy installieren.\n" +
            "2. Auf beiden mit demselben Konto anmelden und einschalten.\n" +
            "3. Einmal verbinden, während Tailscale an ist (z. B. noch zu Hause). Dann merkt sich der PC die Tailscale-Adresse – neu koppeln ist nicht nötig.\n" +
            "Unterwegs nutzt das Handy mobile Daten: etwa 1 MB pro Minute Musik.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(onClick = {
        try { java.awt.Desktop.getDesktop().browse(java.net.URI("https://tailscale.com/download/windows")) } catch (e: Exception) { }
    }) { Text("Tailscale für Windows herunterladen") }
}
