package de.musikplayer.app

import java.io.File

/** Ein Lied aus der Medien-Datenbank. [artist] ist der wirksame Interpret (nach Zuordnung). */
data class Track(
    val id: Long,
    val path: String,
    val title: String,
    val artist: String,
    val tagArtist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val size: Long,
    val modified: Long,
    /** true, wenn der Interpret von dir zugeordnet wurde (Ordner- oder Titel-Zuordnung). */
    val manual: Boolean = false,
    /** Zum Sortieren und Suchen: ohne Akzente, kleingeschrieben. */
    val sortKey: String = Names.fold(title),
    val artistKey: String = Names.fold(artist),
    /** Album: aus Tag oder Unterordner, sonst aus dem Dateinamen („Interpret (1993) - Album - Titel“); leer = keins. */
    val albumName: String = "",
    /** Wie sicher Interpret und Titel stimmen (0–100, siehe [Identity]); 100 = wie in der Datei bzw. von dir gesetzt. */
    val idScore: Int = 100,
    /** Woher die Angabe in der App kommt (z. B. „Kanal-Name … → …“, „MusicBrainz bestätigt“) – für Aufräumen. */
    val idNote: String = "",
    /** Vorschlag für einen anderen Interpreten (MusicBrainz), wenn er nicht sicher genug ist, um ihn gleich zu zeigen. */
    val artistProposal: String? = null,
    /** Titel passend zum Vorschlag (z. B. früher falsch übernommen: „God's promise - Speed Up“ statt „Speed Up“). */
    val proposalTitle: String? = null
) {
    val folder: String get() = File(path).parent ?: ""
    val fileName: String get() = File(path).name
}

data class Playlist(
    val id: String,
    val name: String,
    val trackPaths: List<String>,
    val pinned: Boolean = false,
    val description: String = "",
    /** 0 = kein eigenes Bild, sonst Zeitstempel (damit sich das Bild neu lädt, wenn es ersetzt wird). */
    val coverStamp: Long = 0L,
    /** Wann zuletzt ein Lied hinzugefügt wurde (für die Reihenfolge in der Auswahl). */
    val lastAdded: Long = 0L,
    /** Hörbuch/Podcast-Liste statt Musik-Playlist. */
    val audio: Boolean = false,
    /**
     * Hersteller/Herausgeber (z. B. „Electronic Arts“ bei „Need for Speed Underground 2“): leer = deine eigene Playlist.
     * Mit Hersteller steht sie nicht unter deinen Playlists, sondern nur in der Suche – bis du sie mit „+“ in deine Playlists holst (dieselbe Playlist, keine Kopie).
     */
    val owner: String = "",
    /** Hersteller-Playlist, die du mit „+“ in deine Playlists übernommen hast: dieselbe Playlist, kein Duplikat (wie bei Spotify). */
    val saved: Boolean = false
)

/** Gruppe von Titeln, die vermutlich dasselbe Lied sind. */
data class DupGroup(
    val tracks: List<Track>, val sameSize: Boolean, val reason: String = "", val albumVariant: Boolean = false,
    /** 2 = eindeutig gleich, 1 = sehr wahrscheinlich gleich, 0 = ähnlich (bitte prüfen). */
    val level: Int = 1,
    /** Sicherheit in Prozent. */
    val confidence: Int = 0,
    /** Warum die erste Version empfohlen wird (Qualität, Angaben …). */
    val recommend: String = "",
    /** Pfad → Hinweis zur Version (Bitrate, Klang-Abgleich zur empfohlenen). */
    val notes: Map<String, String> = emptyMap()
)

/** Vorschlag: Ordner ohne eindeutigen Interpret im Tag. */
data class FolderInfo(
    val path: String,
    val name: String,
    val count: Int,
    val unknownCount: Int,
    val suggestion: String?,
    val assigned: String?
)

enum class SortBy(val label: String) { Title("Titel"), Artist("Interpret"), Added("Hinzugefügt"), Duration("Länge"), Plays("Meistgehört") }

/** Off = Liste einmal durch, All = Liste wiederholen, One = Lied wiederholen, Once = nur dieses Lied, dann Stopp. */
enum class RepeatMode { Off, All, One, Once }

/**
 * Während die App selbst den Wiederholen-Stand setzt (Start einer Liste, Fortsetzen), wird nichts zurückgeschrieben.
 * Alles andere (Benachrichtigung, Sperrbildschirm, Auto) wird als Stand der laufenden Liste gemerkt.
 */
object RepeatGuard {
    @Volatile var quietUntil: Long = 0L
    fun quiet(ms: Long = 1500L) { quietUntil = System.currentTimeMillis() + ms }
    fun active(): Boolean = System.currentTimeMillis() < quietUntil
}

/** Gespeicherter Wiederholen-Wert einer Liste; Hersteller-Playlist mit Vorschlägen geht am Ende mit Empfehlungen weiter statt von vorn. */
fun repeatFor(key: String, saved: Int): Int =
    if (saved == 1 && Store.autoplay && Store.playlists.any { "p:" + it.id == key && it.owner.isNotBlank() && !it.audio }) 0 else saved

/** Wiederholen-Modus „Nur dieses Lied“: Der Player hält am Ende des Lieds an (ExoPlayer pauseAtEndOfMediaItems). */
object PlayOnce {
    @Volatile var player: androidx.media3.exoplayer.ExoPlayer? = null
    @Volatile var on: Boolean = false
        set(v) {
            field = v
            player?.let { p -> android.os.Handler(p.applicationLooper).post { p.pauseAtEndOfMediaItems = v } }
        }
}

/**
 * Kontext eines Eintrags der Warteschlange: „p:<id>“, „a:<Interpret>“, „g:<Genre>“, „all“ …
 * Bei Vorschlägen (Autoplay) die Liste, aus der sie kamen – damit Zufall/Wiederholen dort weiter gelten.
 */
fun contextOf(m: androidx.media3.common.MediaItem?): String? {
    if (m == null) return null
    m.mediaMetadata.extras?.getString("from")?.let { return it }
    return m.mediaId.removePrefix("t:").substringBeforeLast(':')
}

/** Lesbarer Name einer Herkunft („Ähnlich wie …“): Playlist, Interpret, Genre, Album; null = Bibliothek/sonst. */
fun sourceLabelOf(src: String?): String? = when {
    src == null -> null
    src.startsWith("p:") -> Store.playlists.firstOrNull { it.id == src.substring(2) }?.name
    src.startsWith("a:") -> src.substring(2)
    src.startsWith("g:") -> src.substring(2)
    src.startsWith("album:") -> src.substringAfterLast(':')
    src.startsWith("radio:") -> Library.tracks.firstOrNull { it.id == src.substring(6).toLongOrNull() }?.title?.let { "Songradio $it" }
    src.startsWith("aradio:") -> src.substring(7)
    else -> null
}

/** Unter welchem Schlüssel Zufall/Wiederholen gespeichert sind: jede Playlist/Hörbuch, Album, Interpret, Genre eigene, von außen geöffnete eigene, sonst „all“. */
fun modeKeyOf(context: String?): String = when {
    context == null -> "all"
    context == External.CONTEXT || context.startsWith(External.PREFIX) -> External.CONTEXT
    context.startsWith("p:") || context.startsWith("a:") || context.startsWith("g:") || context.startsWith("album:") -> context
    else -> "all"
}

/** Gespeicherter Wiederholen-Wert (0–3) → Modus. */
fun repeatModeOf(r: Int): RepeatMode = when (r) { 1 -> RepeatMode.All; 2 -> RepeatMode.One; 3 -> RepeatMode.Once; else -> RepeatMode.Off }

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, sec) else String.format("%d:%02d", m, sec)
}

fun formatSize(b: Long): String {
    if (b < 1024) return "$b B"
    val units = arrayOf("KB", "MB", "GB")
    var v = b.toDouble()
    var i = -1
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024
        i++
    }
    return String.format("%.1f %s", v, units[i])
}
