@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package de.musikplayer.app

import android.graphics.BitmapFactory
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Treffer der Cover-Suche. [kind]: 0 Album/Lied-Cover, 1 Interpreten-Foto. [mayFail]: Bild existiert evtl. nicht (wird dann ausgeblendet). */
data class WebCover(val thumb: String, val full: String, val label: String, val kind: Int = 0, val mayFail: Boolean = false)

private fun httpGet(url: String): ByteArray? = try {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 12000
    c.instanceFollowRedirects = true
    c.setRequestProperty("User-Agent", "Musikplayer/1.0 (Android; https://github.com/DerRolo/Musikplayer)")
    try { if (c.responseCode in 200..299) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
} catch (e: Exception) { null }

private fun jsonArr(bytes: ByteArray?, key: String) = try { bytes?.let { JSONObject(String(it)).optJSONArray(key) } } catch (_: Exception) { null }

/**
 * Kostenlose Cover-Suche ohne Anmeldung, aus mehreren Quellen gleichzeitig:
 * iTunes (Alben + Lieder), Deezer (Alben, Lieder, Interpreten-Fotos), MusicBrainz/Cover Art Archive (auch seltene Veröffentlichungen).
 * Doppelte Bilder fallen weg; am besten passende Treffer stehen vorn.
 */
suspend fun searchCovers(query: String, onPartial: (suspend (List<WebCover>) -> Unit)? = null): List<WebCover> = withContext(Dispatchers.IO) {
    val q = URLEncoder.encode(query, "UTF-8")
    val partial = java.util.Collections.synchronizedList(ArrayList<List<WebCover>>())
    val mutex = kotlinx.coroutines.sync.Mutex()
    // Jede Quelle meldet sich, sobald sie fertig ist – die Anzeige wartet nicht auf die langsamste
    suspend fun report(l: List<WebCover>): List<WebCover> {
        if (onPartial != null && l.isNotEmpty()) mutex.withLock {
            partial += l
            onPartial(rank(query, partial.toList().flatten()))
        }
        return l
    }
    val jobs = listOf(
        async { // iTunes Alben
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://itunes.apple.com/search?term=$q&entity=album&limit=200&country=DE"), "results")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); val a = o.optString("artworkUrl100")
                    if (a.isNotEmpty()) out.add(WebCover(a, a.replace("100x100bb", "1000x1000bb"), o.optString("artistName") + " – " + o.optString("collectionName"))) }
            }
            report(out)
        },
        async { // Deezer Alben
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://api.deezer.com/search/album?q=$q&limit=100"), "data")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i)
                    val thumb = o.optString("cover_medium"); val full = o.optString("cover_xl").ifEmpty { o.optString("cover_big") }
                    if (thumb.isNotEmpty() && full.isNotEmpty()) out.add(WebCover(thumb, full, o.optJSONObject("artist")?.optString("name").orEmpty() + " – " + o.optString("title"))) }
            }
            report(out)
        },
        async { // iTunes Lieder (findet Alben auch über den Liedtitel)
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://itunes.apple.com/search?term=$q&entity=song&limit=200&country=DE"), "results")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); val a = o.optString("artworkUrl100")
                    if (a.isNotEmpty()) out.add(WebCover(a, a.replace("100x100bb", "1000x1000bb"), o.optString("artistName") + " – " + o.optString("trackName"))) }
            }
            report(out)
        },
        async { // Deezer Lieder
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://api.deezer.com/search?q=$q&limit=100"), "data")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); val al = o.optJSONObject("album") ?: continue
                    val thumb = al.optString("cover_medium"); val full = al.optString("cover_xl").ifEmpty { al.optString("cover_big") }
                    if (thumb.isNotEmpty() && full.isNotEmpty()) out.add(WebCover(thumb, full, o.optJSONObject("artist")?.optString("name").orEmpty() + " – " + o.optString("title"))) }
            }
            report(out)
        },
        async { // MusicBrainz + Cover Art Archive
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://musicbrainz.org/ws/2/release-group/?query=$q&fmt=json&limit=60"), "release-groups")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); val id = o.optString("id"); if (id.isEmpty()) continue
                    val artist = o.optJSONArray("artist-credit")?.optJSONObject(0)?.optString("name").orEmpty()
                    out.add(WebCover("https://coverartarchive.org/release-group/$id/front-250", "https://coverartarchive.org/release-group/$id/front-1200",
                        "$artist – " + o.optString("title"), mayFail = true)) }
            }
            report(out)
        },
        async { // Deezer Interpreten-Fotos
            val out = ArrayList<WebCover>()
            jsonArr(httpGet("https://api.deezer.com/search/artist?q=$q&limit=40"), "data")?.let { arr ->
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i)
                    val thumb = o.optString("picture_medium"); val full = o.optString("picture_xl").ifEmpty { o.optString("picture_big") }
                    // Interpreten ohne Foto haben eine leere Bild-Kennung („/artist//“)
                    if (thumb.isNotEmpty() && full.isNotEmpty() && "/artist//" !in full) out.add(WebCover(thumb, full, o.optString("name"), kind = 1)) }
            }
            report(out)
        }
    )
    rank(query, jobs.awaitAll().flatten())
}

/** Karaoke, Tribute, „im Stil von“ … – sind fast nie das gesuchte Cover. Fliegen raus, außer man sucht genau danach. */
private val JUNK = listOf(
    "karaoke", "in the style of", "made famous", "originally performed", "originally by", "tribute", "backing track",
    "backing version", "instrumental version", "sing like", "playback", "cover version", "re-recorded", "rerecorded",
    "sound-alike", "soundalike", "(cover", "[cover", "as performed by", "workout", "lullaby", "lullabies", "8-bit", "8 bit", "music box", "piano tribute"
)

/** Sammelalben („Classics“, „Hits der 80er“ …) – nach hinten, nicht raus. */
private val COMPILATION = listOf(
    "various artists", "verschiedene interpreten", "classics", "hits", "collection", "compilation", "greatest", "best of",
    "the best", "bravo", "now that", "anthology", "essential"
)

/**
 * Doppelte raus, Karaoke & Co. raus. Vorn: Treffer vom gesuchten Interpreten mit den meisten Suchwörtern;
 * Sammelalben nach hinten (sonst Reihenfolge der Quellen).
 */
private fun rank(query: String, all: List<WebCover>): List<WebCover> {
    val seen = HashSet<String>()
    val fq = Names.fold(query)
    val qLow = query.lowercase()
    val unique = all.filter { seen.add(it.full.substringBefore('?')) }
        .filter { c -> val l = c.label.lowercase(); JUNK.none { it in l && it !in qLow } }
    val words = fq.split(' ', '-', '–').filter { it.length > 1 }
    if (words.isEmpty()) return unique
    return unique.sortedByDescending { c ->
        val l = Names.fold(c.label)
        val artist = Names.fold(c.label.substringBefore(" – "))
        var score = words.count { it in l } * 2
        if (artist.isNotEmpty() && (fq.contains(artist) || artist.split(' ').filter { it.length > 1 }.all { it in fq })) score += 5
        val low = c.label.lowercase()
        if (COMPILATION.any { it in low && it !in qLow }) score -= 4
        score
    }
}

/** Zuletzt gesuchte Begriffe: beim erneuten Antippen sofort da. */
private val searchCache = object : android.util.LruCache<String, List<WebCover>>(30) {}

private val thumbCache = object : android.util.LruCache<String, ImageBitmap>(160) {}

/** Vorschaubild aus dem Web. [onFail] wird gerufen, wenn es das Bild nicht gibt. */
@Composable
private fun WebThumb(url: String, modifier: Modifier, onFail: (() -> Unit)? = null) {
    val bmp by produceState<ImageBitmap?>(thumbCache.get(url), url) {
        // Wichtig: bei neuem Bild neu ansetzen – sonst bleibt das Bild der vorigen Suche an dieser Stelle stehen
        value = thumbCache.get(url)
        if (value != null) return@produceState
        val b = withContext(Dispatchers.IO) {
            httpGet(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
        if (b != null) { thumbCache.put(url, b); value = b } else onFail?.invoke()
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}


@Composable
fun EditCoverPreview(track: Track, uri: android.net.Uri? = null, url: String? = null, resetPending: Boolean = false, modifier: Modifier = Modifier) {
    if (resetPending) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text("♪", style = MaterialTheme.typography.titleLarge) }
    } else if (url != null) {
        WebThumb(url, modifier)
    } else if (uri != null) {
        val ctx = LocalContext.current
        val bmp by produceState<ImageBitmap?>(null, uri) {
            value = withContext(Dispatchers.IO) { try { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() } } catch (_: Exception) { null } }
        }
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) { bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
    } else {
        Cover(listOf(track), track.title, modifier)
    }
}

private const val COVER_PAGE = 9 // 3 × 3 pro Seite

/**
 * „Cover ändern“: eigenes Bild aus der Galerie oder Websuche (Vorschlag aus Interpret + Titel/Album vorausgefüllt).
 * Treffer aus mehreren Quellen, seitenweise (wischen oder ‹ ›), mit Filter und Vorschlägen für andere Suchbegriffe.
 * Genau eines von [onUri]/[onUrl] wird aufgerufen; [onReset] nur wenn ein eigenes Cover gesetzt ist.
 */
@Composable
fun CoverPickerDialog(
    initialQuery: String,
    onDismiss: () -> Unit,
    onUri: (android.net.Uri) -> Unit,
    onUrl: (String) -> Unit,
    onReset: (() -> Unit)? = null,
    suggestions: List<String> = emptyList()
) {
    val ctx = LocalContext.current
    var browser by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(initialQuery) }
    var loading by remember { mutableStateOf(true) }
    var filter by remember { mutableIntStateOf(0) } // 0 Alle, 1 Cover, 2 Interpreten-Fotos
    val results = remember { mutableStateListOf<WebCover>() }
    var now by remember { mutableIntStateOf(0) } // „Suchen“ auf der Tastatur: ohne Wartezeit
    // Sucht schon beim Tippen (kurze Pause nach der letzten Eingabe). Schon gesuchte Begriffe sind sofort da;
    // sonst bleiben die alten Treffer stehen, bis die erste Quelle antwortet, und füllen sich dann nach und nach.
    LaunchedEffect(query, now) {
        val q = query.trim()
        if (q.isBlank()) { results.clear(); loading = false; return@LaunchedEffect }
        searchCache.get(q.lowercase())?.let { c -> results.clear(); results.addAll(c); loading = false; return@LaunchedEffect }
        loading = true
        if (now == 0) kotlinx.coroutines.delay(300)
        // Neue Treffer kommen nur hinten dran – schon sichtbare Cover wandern nicht mehr (nichts „ploppt“ davor)
        fun merge(part: List<WebCover>) { val seen = results.map { it.full }.toHashSet(); results.addAll(part.filter { it.full !in seen }) }
        results.clear()
        val r = searchCovers(q) { part -> withContext(Dispatchers.Main) { merge(part) } }
        searchCache.put(q.lowercase(), results.toList().ifEmpty { r })
        merge(r)
        loading = false
    }
    val shown = results.filter { filter == 0 || (filter == 1 && it.kind == 0) || (filter == 2 && it.kind == 1) }
    val pages = maxOf(1, (shown.size + COVER_PAGE - 1) / COVER_PAGE)
    val pager = rememberPagerState { pages }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query, filter) { if (pager.currentPage != 0) pager.scrollToPage(0) }
    val chips = remember(initialQuery, suggestions) { (listOf(initialQuery) + suggestions).map { it.trim() }.filter { it.isNotBlank() }.distinct() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { onUri(uri); onDismiss() }
    }
    if (browser) CoverWebSearch(
        query.trim() + " cover", onClose = { browser = false },
        onUrl = { u -> onUrl(u); onDismiss() }, onUri = { u -> onUri(u); onDismiss() }
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.96f).heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.94f).dp),
        title = { Text("Cover ändern") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { picker.launch("image/*") }) {
                        Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Text("  Aus meinen Bildern")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { browser = true }) { Text("Bilder im Internet") }
                }
                OutlinedTextField(
                    query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Im Web suchen") },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Leeren") }
                        else Icon(Icons.Filled.Search, null)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { now++ })
                )
                // Andere Suchbegriffe mit einem Tipp (z. B. nur Interpret oder Interpret + Album)
                if (chips.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in chips) FilterChip(selected = query.trim() == c, onClick = { query = c }, label = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Alle", "Cover", "Interpreten-Fotos").forEachIndexed { i, l ->
                        FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(l) })
                    }
                }
                // dünner Balken statt Kreisel, solange noch Quellen antworten
                Box(Modifier.fillMaxWidth().height(2.dp)) { if (loading) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
                val gridH = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp.coerceIn(240.dp, 430.dp)
                Box(Modifier.fillMaxWidth().height(gridH)) {
                    when {
                        loading && results.isEmpty() -> Text("Suche …", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        shown.isEmpty() -> Text(
                            "Nichts gefunden (Internet an?). Anderen Suchbegriff probieren – oft hilft nur der Interpret oder nur das Album.",
                            Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> HorizontalPager(pager, Modifier.fillMaxSize(), beyondBoundsPageCount = 1) { page ->
                            val items = shown.drop(page * COVER_PAGE).take(COVER_PAGE)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (row in items.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (r in row) Column(Modifier.weight(1f)) {
                                        WebThumb(
                                            r.thumb,
                                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { onUrl(r.full); onDismiss() },
                                            onFail = if (r.mayFail) ({ results.remove(r) }) else null
                                        )
                                        Text(r.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
                if (shown.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
                        Icon(Icons.Filled.ChevronLeft, "Vorherige Seite")
                    }
                    Text(
                        "Seite ${pager.currentPage + 1} von $pages · ${shown.size} Treffer" + if (loading) " …" else "",
                        Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < pages - 1) {
                        Icon(Icons.Filled.ChevronRight, "Nächste Seite")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        dismissButton = onReset?.let { r -> { TextButton(onClick = { r(); onDismiss() }) { Text("Zurücksetzen") } } }
    )
}


/**
 * Bildersuche im Internet direkt in der App: Bild antippen (vergrößern), dann lange drücken → „Als Cover verwenden“.
 * Kein Herunterladen und Zurückgehen mehr nötig.
 */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
fun CoverWebSearch(query: String, onClose: () -> Unit, onUrl: (String) -> Unit, onUri: (android.net.Uri) -> Unit) {
    val ctx = LocalContext.current
    var picked by remember { mutableStateOf<String?>(null) }
    var wv by remember { mutableStateOf<android.webkit.WebView?>(null) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (wv?.canGoBack() == true) wv?.goBack() else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Schließen") }
                    Text("Bild lange drücken → als Cover verwenden", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { c ->
                        android.webkit.WebView(c).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = android.webkit.WebViewClient()
                            setOnLongClickListener {
                                val r = hitTestResult
                                if ((r.type == android.webkit.WebView.HitTestResult.IMAGE_TYPE || r.type == android.webkit.WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && !r.extra.isNullOrBlank()) {
                                    picked = r.extra; true
                                } else false
                            }
                            loadUrl("https://www.google.com/search?tbm=isch&q=" + android.net.Uri.encode(query))
                            wv = this
                        }
                    },
                    onRelease = { it.destroy(); wv = null }
                )
            }
        }
    }
    picked?.let { u ->
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("Als Cover verwenden?") },
            text = { if (u.startsWith("data:")) Text("Dieses Bild aus der Suche als Cover nehmen?") else WebThumb(u, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp))) },
            confirmButton = {
                TextButton(onClick = {
                    picked = null
                    if (u.startsWith("data:image")) {
                        // Vorschaubild steckt direkt in der Seite: in eine Datei schreiben und als eigenes Bild nehmen
                        try {
                            val bytes = android.util.Base64.decode(u.substringAfter("base64,"), android.util.Base64.DEFAULT)
                            val f = java.io.File(ctx.cacheDir, "web_cover_${System.currentTimeMillis()}.jpg").also { it.writeBytes(bytes) }
                            onUri(android.net.Uri.fromFile(f))
                        } catch (_: Exception) { }
                    } else onUrl(u)
                }) { Text("Verwenden") }
            },
            dismissButton = { TextButton(onClick = { picked = null }) { Text("Abbrechen") } }
        )
    }
}
