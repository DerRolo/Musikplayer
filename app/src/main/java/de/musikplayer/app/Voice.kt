package de.musikplayer.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable

/**
 * Sprachsteuerung: „Spiel Interstellar“, „Spiele Hans Zimmer“, „Spiel Rock zufällig“, „Spiel meine Lieblingssongs“.
 * Wird genutzt vom Mikrofon im Suchfeld, von Googles „Spiele … mit Musikplayer“ (MEDIA_PLAY_FROM_SEARCH) und von
 * Android Auto / Assistant über die Mediensitzung. Gesucht wird nur in der eigenen Bibliothek.
 */
object Voice {
    data class Result(val tracks: List<Track>, val start: Int, val context: String, val shuffle: Boolean, val label: String)

    /** Vom ViewModel gesetzt: Ergebnis abspielen (in der App). */
    @Volatile var onPlay: ((Result) -> Unit)? = null

    private val PLAY_WORDS = Regex("^(bitte\\s+)?(spiele?|spiel mal|abspielen|starte?|hör(e|en)?|play|leg\\s+auf)\\s+", RegexOption.IGNORE_CASE)
    private val FILLER = Regex("\\b(bitte|mal|doch|etwas|ein paar|einige|lieder|songs?|musik|titel|mit musikplayer|auf musikplayer|in musikplayer|aus meiner bibliothek)\\b", RegexOption.IGNORE_CASE)
    private val SHUFFLE = Regex("\\b(zufällig|durcheinander|gemischt|shuffle|random)\\b", RegexOption.IGNORE_CASE)

    /** Beginnt der gesprochene Text mit „spiel …“ o. ä.? Dann direkt abspielen statt nur suchen. */
    fun isPlayCommand(text: String) = PLAY_WORDS.containsMatchIn(text.trim())

    /**
     * Gesprochenen Text in Lieder übersetzen. Reihenfolge: Lieblingssongs, Playlist, Genre, Interpret, Album,
     * „Titel von Interpret“, Titel, sonst alles, was die Suche findet. Leer = alles zufällig.
     */
    fun resolve(raw: String?): Result? {
        val tracks = Library.tracks
        if (tracks.isEmpty()) return null
        var q = (raw ?: "").trim().replace(PLAY_WORDS, "")
        val shuffle = SHUFFLE.containsMatchIn(q)
        q = q.replace(SHUFFLE, " ").replace(FILLER, " ").replace(Regex("^(von|vom|die|das|den|der)\\s+", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim()
        val f = Names.fold(q)
        if (f.isEmpty()) return Result(tracks.shuffled(), 0, "all", true, "Alle Lieder")
        fun ofPaths(paths: List<String>): List<Track> { val by = tracks.associateBy { it.path }; return paths.mapNotNull { by[it] } }
        // Hörbuch weiterhören („Hörbuch weiterhören“, „weiterhören“, „Hörbuch“): das zuletzt gehörte mit Stand
        if (f.contains("weiterhor") || f == "horbuch" || f == "horbucher" || f.startsWith("horbuch weiter")) {
            val book = Store.playlists.filter { it.audio }.mapNotNull { p -> BookMarks.resumable(p.id)?.let { p to it.t } }.maxByOrNull { it.second }?.first
            if (book != null) ofPaths(book.trackPaths).takeIf { it.isNotEmpty() }?.let { l -> return Result(l, BookMarks.startIndex("p:${book.id}", l), "p:${book.id}", false, book.name) }
        }
        // Lieblingssongs
        if (f.contains("lieblings") || f.contains("favorit")) {
            val l = ofPaths(Store.playlists.firstOrNull { it.id == FAV_ID }?.trackPaths.orEmpty())
            if (l.isNotEmpty()) return Result(l, 0, "p:$FAV_ID", shuffle, "Lieblingssongs")
        }
        // Playlist (genau oder enthalten)
        val pl = Store.playlists.firstOrNull { Names.fold(it.name) == f } ?: Store.playlists.firstOrNull { f.length >= 4 && Names.fold(it.name).contains(f) }
        // Hörbuch: beim gemerkten Kapitel weiter (nie gemischt)
        if (pl != null) ofPaths(pl.trackPaths).takeIf { it.isNotEmpty() }?.let {
            return if (pl.audio) Result(it, BookMarks.startIndex("p:${pl.id}", it), "p:${pl.id}", false, pl.name) else Result(it, 0, "p:${pl.id}", shuffle, pl.name)
        }
        // Genre
        Genres.all(tracks).firstOrNull { Names.fold(it.first) == f }?.let { (g, l) -> return Result(l, 0, "g:$g", true, g) }
        // Interpret
        val byArtist = tracks.groupBy { it.artist }
        val artist = byArtist.keys.firstOrNull { Names.fold(it) == f } ?: byArtist.keys.filter { it != UNKNOWN_ARTIST && f.length >= 4 && Names.fold(it).contains(f) }.maxByOrNull { byArtist[it]?.size ?: 0 }
        if (artist != null) byArtist[artist]?.let { l -> return Result(l.sortedBy { it.sortKey }, 0, "a:$artist", true, artist) }
        // Album
        tracks.filter { it.albumName.isNotBlank() && Names.fold(it.albumName) == f }.takeIf { it.isNotEmpty() }?.let { l ->
            return Result(l, 0, "album", shuffle, l.first().albumName)
        }
        // „Titel von Interpret“
        Regex("^(.+?)\\s+von\\s+(.+)$").find(f)?.let { m ->
            val (tt, aa) = m.destructured
            tracks.firstOrNull { Names.fold(it.title).contains(tt.trim()) && Names.fold(it.artist).contains(aa.trim()) }?.let { t -> return single(t) }
        }
        // Titel: genau, dann beginnt mit, dann enthält
        (tracks.firstOrNull { it.sortKey == f } ?: tracks.firstOrNull { it.sortKey.startsWith(f) } ?: tracks.firstOrNull { f.length >= 3 && it.sortKey.contains(f) })
            ?.let { return single(it) }
        // sonst alles, was die normale Suche findet
        val hits = filterTracks(tracks, q)
        if (hits.isNotEmpty()) return Result(hits, 0, "s", shuffle, "„$q“")
        return null
    }

    /** Einzelnes Lied: danach geht es mit „Danach ähnliche Musik“ weiter (wenn eingeschaltet). */
    private fun single(t: Track) = Result(listOf(t), 0, "s", false, t.title)
}

/** Mikrofon-Knopf (z. B. im Suchfeld): Google-Spracheingabe auf Deutsch, Ergebnis als Text. */
@Composable
fun MicButton(onText: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
        }
    }
    IconButton(onClick = {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "z. B. „Spiel Interstellar“ oder ein Suchbegriff")
        try { launcher.launch(i) } catch (e: ActivityNotFoundException) {
            android.widget.Toast.makeText(ctx, "Keine Spracheingabe auf diesem Smartphone (Google-App nötig)", android.widget.Toast.LENGTH_LONG).show()
        }
    }) { Icon(Icons.Filled.Mic, "Sprechen") }
}
