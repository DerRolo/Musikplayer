@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package de.musikplayer.desktop

import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material3.Surface
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Computer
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
import androidx.compose.foundation.layout.heightIn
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
    val key = "$id:$px:${Local.coverGen}"
    val img by produceState(coverCache[key], key) {
        // Wichtig: bei jedem Liedwechsel neu ansetzen – sonst bleibt das Bild des vorigen Liedes stehen
        value = coverCache[key]
        if (id == null || value != null || key in coverMissing) return@produceState
        // Lied liegt am PC: eigenes Cover, cover.jpg/folder.jpg daneben oder aus der Datei; sonst (Lied nur am Handy) vom Handy
        if (withContext(Dispatchers.Default) { PcLibrary.byId(id) != null }) { value = withContext(Dispatchers.IO) { LocalCovers.load(id, px) }?.also { coverCache[key] = it }; if (value == null) coverMissing.add(key); return@produceState }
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
                "Auf dem Smartphone: Optionen → Meine Geräte → „Für meine Geräte erreichbar“ einschalten. " +
                    "PC und Smartphone müssen im selben Netz sein (Kabel und WLAN am selben Router geht).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Eine Liste abspielen: höchstens 1000 Lieder rund um das angeklickte schicken. [sh] = Zufall dieser Liste setzen (null = wie gespeichert). */
internal fun play(list: List<RTrack>, index: Int, ctx: String = "", sh: Boolean? = null) {
    if (list.isEmpty()) return
    val from = (index - 200).coerceAtLeast(0)
    val to = (from + 1000).coerceAtMost(list.size)
    PhoneLink.playList(list.subList(from, to).map { it.id }, index - from, ctx, sh)
}

/** Schlüssel für gemerkten Zufall/Wiederholen: wie am Smartphone jede Playlist/Hörbuch, Album, Interpret, Genre eigen; sonst „all“. */
internal fun pcModeKey(ctx: String): String =
    if (ctx.startsWith("p:") || ctx.startsWith("a:") || ctx.startsWith("g:") || ctx.startsWith("album:")) ctx else "all"

/**
 * Zufall-Schalter für Listen (wie bei Spotify und am Smartphone): je Playlist eigener Zustand, sonst einer für die Bibliothek.
 * Schaltet nur um – ▶ startet dann zufällig (zufälliges erstes Lied, Rest gemischt) oder der Reihe nach.
 */
object PcShuffle {
    var tick by androidx.compose.runtime.mutableStateOf(0)
        private set
    private fun key(ctx: String) = "shuffle." + pcModeKey(ctx)
    fun on(ctx: String): Boolean { tick; return Prefs.ui(key(ctx), 0) == 1 }
    fun toggle(ctx: String) {
        val now = !on(ctx)
        Prefs.setUi(key(ctx), if (now) 1 else 0); tick++
        PhoneLink.message = if (now) "Zufall an" else "Zufall aus"
        // läuft diese Liste gerade: auch die Wiedergabe umschalten
        val s = PhoneLink.state
        if (s != null && ctx.isNotEmpty() && s.ctx == ctx && s.shuffle != now) PhoneLink.shuffle()
    }
}

/** ▶ einer Liste: mit dem Zufall-Schalter dieser Liste. */
internal fun playButton(list: List<RTrack>, ctx: String = "") {
    if (list.isEmpty()) return
    val sh = PcShuffle.on(ctx)
    play(list, if (sh) list.indices.random() else 0, ctx, sh)
}

@Composable
internal fun ShuffleToggle(ctx: String, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val on = PcShuffle.on(ctx)
    Tip(if (on) "Zufall aus (spielt nicht los)" else "Zufall an (spielt nicht los)") {
        IconButton(onClick = { PcShuffle.toggle(ctx) }) { Icon(Icons.Filled.Shuffle, if (on) "Zufall aus" else "Zufall an", Modifier.size(size), tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant) }
    }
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
                if (PhoneLink.outputIsPc) "Spielt auf diesem PC · Musik kommt vom Smartphone" else "Spielt auf: ${if (s.out == "phone") s.name else s.outName}",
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
    var tab by remember { mutableStateOf(Prefs.ui("pc.opt", 0).coerceIn(0, 6)) }
    LaunchedEffect(Nav.updateRequest) {
        if (Nav.updateRequest) { Nav.updateRequest = false; tab = 6; Prefs.setUi("pc.opt", 6); Updater.check(manual = true) }
    }
    LaunchedEffect(Nav.dupesRequest) {
        if (Nav.dupesRequest) { Nav.dupesRequest = false; tab = 5; Prefs.setUi("pc.opt", 5); PcDupes.levelRequest = 2 }
    }
    val head: @Composable () -> Unit = {
        Text("Optionen", style = MaterialTheme.typography.headlineSmall)
        OptionTiles(tab) { i -> tab = i; Prefs.setUi("pc.opt", i) }
        HorizontalDivider()
    }
    // „Stille & Lautstärke“ nutzt das ganze Fenster (Liste füllt den Rest, nichts davor scrollt weg)
    if (tab == 4 || tab == 5 || tab == 7) Column(Modifier.fillMaxSize().padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        head()
        when (tab) { 4 -> AdjustPage(Modifier.weight(1f)); 5 -> PcDupesPage(Modifier.weight(1f)); else -> PcCleanupPage(Modifier.weight(1f)) }
    } else ScrollPage(spacing = 10.dp) {
        head()
        when (tab) {
            0 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name, den das Smartphone anzeigt") }, singleLine = true, modifier = Modifier.width(360.dp))
                    TextButton(onClick = { Prefs.pcName = name.trim().ifBlank { Prefs.pcName }; Prefs.save() }, enabled = name.trim() != Prefs.pcName) { Text("Speichern") }
                    InfoButton("Name", "Der neue Name erscheint auf dem Smartphone nach dem nächsten Koppeln.")
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Switch(Edit.on, { Edit.set(it) })
                    Text("Am PC bearbeiten")
                    InfoButton("Bearbeiten am PC", "Ist der Schalter an, kannst du Namen übernehmen, Interpret, Album, Genres und Cover ändern, Herz setzen und sperren – über ⋮ an jedem Lied oder durch Anklicken im großen Player. Das Smartphone muss dafür nicht verbunden sein.\n\nDateinamen ändert der PC direkt; alles andere steht in den gemeinsamen Daten im Sync-Ordner (.musikplayer). Das Smartphone übernimmt es von dort – und umgekehrt. Haben beide dasselbe Lied geändert, gilt die neuere Änderung; verschiedene Änderungen gelten beide.")
                }
                BlockedSongs()
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gekoppelte Smartphones", style = MaterialTheme.typography.titleMedium, color = ORANGE, modifier = Modifier.weight(1f))
                    InfoButton("Hinweise", "• Windows fragt beim ersten Koppeln, ob Rolofy ins Netz darf: „Zulassen“ (private Netzwerke) wählen.\n• Das Smartphone muss an sein und „Für meine Geräte erreichbar“ eingeschaltet haben. Die App muss dort nicht offen sein.\n• Die Musik bleibt auf dem Smartphone und wird zum PC gestreamt.")
                }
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
                OutlinedButton(onClick = onPair) { Text("Smartphone koppeln") }
            }
            1 -> {
                Text("Anzeige", style = MaterialTheme.typography.titleMedium, color = ORANGE)
                var scale by remember { mutableStateOf(Prefs.uiScale) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Größe")
                    for ((label, v) in listOf("Klein" to 1.0f, "Normal" to 1.15f, "Groß" to 1.35f, "Sehr groß" to 1.6f)) {
                        FilterChip(scale == v, { scale = v; Prefs.uiScale = v; Prefs.save() }, label = { Text(label) })
                    }
                    InfoButton("Anzeige-Größe", "Skaliert die ganze Oberfläche (Schrift, Bilder, Abstände). Auch mit Strg + Mausrad. Vollbild: F11 oder im Profilmenü.")
                }
                HorizontalDivider()
                DesignSection()
                HorizontalDivider()
                LyricsSection()
            }
            2 -> {
                FastSyncRow()
                AutoSyncRow()
                HorizontalDivider()
                MusicFolders()
                HorizontalDivider()
                PcLibCompare()
                HorizontalDivider()
                TailscaleSection()
            }
            3 -> { PcStatusOverview(); BackgroundTasks(always = true); HorizontalDivider(); SoundIdStatus(); HorizontalDivider(); GenreStatus(); HorizontalDivider(); IdentityStatus(); HorizontalDivider(); TagsStatus() }
            else -> {
                Text("Installiert: Version ${BuildInfo.VERSION} (Build ${BuildInfo.BUILD})")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(auto, { auto = it; Prefs.autoUpdate = it; Prefs.save() })
                    Text("Beim Start nach Update suchen")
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
                LogSection()
                HorizontalDivider()
                ExportSection()
            }
        }
    }
    remove?.let { p ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("${p.name} entfernen?") },
            text = { Text("Die Verbindung zu diesem Smartphone wird getrennt. Auf dem Smartphone kannst du sie unter „Meine Geräte“ ebenfalls entfernen.") },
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
        title = { Text(if (Pairing.paired != null) "Gekoppelt" else "Smartphone koppeln") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val done = Pairing.paired
                if (done != null) {
                    Text("Fertig: $done ist mit diesem PC gekoppelt. Unten siehst du gleich, was auf dem Smartphone läuft.")
                    return@Column
                }
                Text("Auf dem Smartphone: Rolofy → Optionen → Meine Geräte → „PC koppeln“ und diesen Code scannen.")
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
                    "PC und Smartphone müssen im selben Netz sein. Fragt Windows nach dem Netzwerkzugriff: „Zulassen“.",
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
            mine != null && phoneHasTs -> "Tailscale ist auf diesem PC an ($mine) und das Smartphone kennt es auch. Unterwegs verbindet sich die App automatisch."
            mine != null -> "Tailscale ist auf diesem PC an ($mine). Auf dem Smartphone fehlt es noch (oder es war dort noch nie an)."
            else -> "Tailscale ist auf diesem PC nicht an. Ohne Tailscale klappt es nur im selben Netz."
        }
    )
    Text(
        "So geht's (einmalig, kostenlos für private Nutzung):\n" +
            "1. Tailscale auf dem PC und auf dem Smartphone installieren.\n" +
            "2. Auf beiden mit demselben Konto anmelden und einschalten.\n" +
            "3. Einmal verbinden, während Tailscale an ist (z. B. noch zu Hause). Dann merkt sich der PC die Tailscale-Adresse – neu koppeln ist nicht nötig.\n" +
            "Unterwegs nutzt das Smartphone mobile Daten: etwa 1 MB pro Minute Musik.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(onClick = {
        try { java.awt.Desktop.getDesktop().browse(java.net.URI("https://tailscale.com/download/windows")) } catch (e: Exception) { }
    }) { Text("Tailscale für Windows herunterladen") }
}

/** Gesperrte Lieder (am PC oder Handy gesperrt) – hier wieder entsperren. */
@Composable
private fun BlockedSongs() {
    @Suppress("UNUSED_VARIABLE") val tick = PcShared.tick
    PhoneLink.library // baut die Liste der gesperrten Lieder mit auf
    val list = Local.blocked
    if (list.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text((if (open) "▾ " else "▸ ") + "Gesperrte Lieder (${list.size})") }
    if (open) for (t in list.take(300)) Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t.title, maxLines = 1)
            Text(t.artist + " · " + t.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        TextButton(onClick = { PhoneLink.edit("unblock", listOf(t.id)) }) { Text("Entsperren", color = ORANGE) }
    }
}


private class OptTab(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val tip: String)

/** Große Symbole statt Textreitern; Kurzinfo beim Darüberfahren. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun OptionTiles(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(
        OptTab(Icons.Filled.Computer, "Dieser PC", "Name, gekoppelte Smartphones, Bearbeiten, Gesperrte"),
        OptTab(Icons.Filled.Palette, "Design", "Größe, Farben, Songtexte"),
        OptTab(Icons.Filled.Sync, "Sync", "Schnell-Sync, Musikordner, Tailscale"),
        OptTab(Icons.Filled.GraphicEq, "Klang & Suche", "Hintergrundaufgaben, Klang-IDs, Genres, erweiterte Textsuche"),
        OptTab(Icons.Filled.VolumeUp, "Stille und Lautstärke", "Stille überspringen, Lautstärke angleichen"),
        OptTab(Icons.Filled.ContentCopy, "Duplikate", "Doppelte Lieder finden und aufräumen"),
        OptTab(Icons.Filled.SystemUpdate, "Update", "Version prüfen und installieren, Protokoll, Prüfdaten exportieren"),
        OptTab(Icons.Filled.CleaningServices, "Aufräumen", "Namen & Interpreten, Interpret prüfen, ohne Interpret, Einsortieren, Kombi-Ordner, Alben, Duplikate")
    )
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((i, t) in tabs.withIndex()) {
            val on = i == selected
            androidx.compose.foundation.TooltipArea(
                tooltip = { Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface) { Text(t.tip, Modifier.padding(8.dp), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodySmall) } },
                delayMillis = 300
            ) {
                Column(
                    Modifier.width(136.dp).heightIn(min = 112.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (on) ORANGE.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .then(if (on) Modifier.border(2.dp, ORANGE, RoundedCornerShape(14.dp)) else Modifier)
                        .clickable { onSelect(i) }.padding(vertical = 12.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(t.icon, t.label, Modifier.size(48.dp), tint = if (on) ORANGE else MaterialTheme.colorScheme.onSurface)
                    Text(t.label, style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = if (on) ORANGE else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Prüfdaten (Aufräumen, Erkennung, Textsuche …) als eine Datei – zum Weitergeben, um die Erkennung zu verbessern. */
@Composable
private fun ExportSection() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Prüfdaten exportieren", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        InfoButton("Prüfdaten exportieren", "Legt eine Datei in „Downloads“ ab mit allem, was die App beim Aufräumen und Erkennen herausfindet: " +
            "Namensvorschläge und erkannte Interpreten mit Sicherheit und Grund, Interpret prüfen (MusicBrainz), Lieder ohne Interpret, Einsortieren, " +
            "Kombi-Ordner, ähnliche Alben, Duplikate, Namen-Filter, Genres und die Wörter der erweiterten Textsuche – je Lied mit den Original-Tags.\n\n" +
            "Gedacht zum Weitergeben (z. B. an Claude), um zu prüfen, wie genau die Erkennung ist, und sie zu verbessern. " +
            "Enthält Pfade und Namen deiner Musik, keine Audiodaten. Am Smartphone gibt es dasselbe (Optionen › Aufräumen, ganz unten).")
    }
    OutlinedButton(onClick = { PcExport.run() }) { Text("Exportieren (PC)") }
}

/** Protokoll (Log) von PC und Smartphone herunterladen – zwei Dateien in „Downloads“. */
@Composable
private fun LogSection() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Protokoll", style = MaterialTheme.typography.titleMedium, color = ORANGE)
        InfoButton("Protokoll", "Die App schreibt intern mit, was passiert (Start, Verbindung, Synchronisation, Fehler, Abstürze). Ältere Einträge werden nach und nach überschrieben.\n\n„Herunterladen“ legt das Protokoll des PCs und – wenn verbunden – das des Smartphones als zwei Dateien in „Downloads“ ab.")
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            busy = true
            scope.launch { note = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppLog.saveBoth() }; busy = false }
        }, enabled = !busy) { Text(if (PhoneLink.connected) "Herunterladen (PC + Smartphone)" else "Herunterladen (PC)") }
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}
