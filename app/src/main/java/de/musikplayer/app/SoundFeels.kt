package de.musikplayer.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Klangprofile aller Lieder ([SoundFeel]: Tempo, Energie, Helligkeit, Takt) – für die Vorschläge.
 * Neue Lieder bekommen ihr Profil zusammen mit der Klang-ID; für ältere rechnet die Hintergrund-Analyse es einmal nach.
 * Über den Sync-Ordner („.musikplayer/feel/<Gerät>.txt“) teilen sich Smartphone und PC die Arbeit: was ein Gerät
 * berechnet hat, übernimmt das andere (gleicher Pfad und gleiche Größe) – jedes Lied wird nur einmal berechnet.
 */
object SoundFeels {
    private class E(val size: Long, val feel: SoundFeel.Feel?)

    private val map = ConcurrentHashMap<String, E>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var loaded = false
    @Volatile private var dirty = 0
    @Volatile private var sharedDirty = true
    private var file: File? = null

    var running by mutableStateOf(false)
        private set
    var total by mutableIntStateOf(-1)
        private set
    var done by mutableIntStateOf(0)
        private set
    var batchTotal by mutableIntStateOf(0)
        private set
    var batchDone by mutableIntStateOf(0)
        private set
    /** In diesem Durchgang selbst berechnet bzw. vom anderen Gerät übernommen (für die gemeinsame Anzeige). */
    var computedRun by mutableIntStateOf(0)
        private set
    var adoptedRun by mutableIntStateOf(0)
        private set
    /** Schon gelesene Dateien der anderen Geräte (Name → Stand) – nur Geänderte neu lesen. */
    private val seenShared = ConcurrentHashMap<String, Long>()

    /** Profil eines Liedes (null = noch keins oder nicht möglich). */
    fun of(t: Track): SoundFeel.Feel? = map[t.path]?.takeIf { it.size == t.size }?.feel
    private fun known(t: Track): Boolean = map[t.path]?.size == t.size
    /** Für die Gesamtübersicht. */
    fun knownCount(ctx: Context, tracks: List<Track>): Int { load(ctx); return tracks.count { known(it) } }

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.applicationContext.filesDir, "soundfeel.txt"); file = f
        try {
            if (!f.isFile) return
            f.bufferedReader().use { r ->
                if (r.readLine() != "V${SoundFeel.VERSION}") return@use
                r.forEachLine { l ->
                    val p = l.split('\t'); if (p.size < 3) return@forEachLine
                    map[p[0]] = E(p[1].toLongOrNull() ?: return@forEachLine, if (p[2].isEmpty()) null else SoundFeel.decode(p[2]))
                }
            }
        } catch (e: Exception) { }
    }

    @Synchronized
    private fun save() {
        val f = file ?: return
        val tmp = File(f.path + ".tmp")
        try {
            tmp.bufferedWriter().use { w ->
                w.write("V${SoundFeel.VERSION}\n")
                for ((p, e) in map) w.write(p + "\t" + e.size + "\t" + (e.feel?.encode() ?: "") + "\n")
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            dirty = 0
        } catch (e: Exception) { tmp.delete() }
    }

    /** Ergebnis eintragen (auch null = „ging nicht“, damit es nicht ständig neu versucht wird). */
    fun put(t: Track, feel: SoundFeel.Feel?) {
        map[t.path] = E(t.size, feel)
        dirty++; sharedDirty = true
    }

    /** Profil einer umbenannten/neu getaggten Datei übernehmen (gleicher Ton, anderer Pfad bzw. andere Größe). */
    fun carry(oldPath: String, t: Track) {
        val e = map[oldPath] ?: return
        if (e.feel != null && map[t.path]?.size != t.size) put(t, e.feel)
    }

    fun remap(changes: Map<String, String>) {
        for ((a, b) in changes) map.remove(a)?.let { map[b] = it; dirty++; sharedDirty = true }
    }

    /** Fehlende Profile im Hintergrund berechnen (läuft nach den Klang-IDs, die gleich ein Profil mitliefern). */
    fun start(ctx: Context, delayMs: Long = 0L) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        job = scope.launch {
            running = true
            if (delayMs > 0) delay(delayMs)
            load(app)
            Library.ensureLoaded(app)
            // erst die Klang-IDs fertig werden lassen – sie berechnen das Profil neuer Lieder gleich mit
            while (SoundPrints.running && isActive) delay(5_000)
            val all = Library.allTracks.toList()
            val paths = all.map { it.path }.toHashSet()
            map.keys.filter { it !in paths }.forEach { map.remove(it); dirty++ }
            adoptShared(all.filter { !known(it) })
            val todo = all.filter { !known(it) }.sortedWith(compareBy({ it.artist.lowercase() }, { it.albumName.lowercase() }, { it.title.lowercase() })).asReversed()
            total = all.size; done = all.size - todo.size
            batchTotal = todo.size; batchDone = 0; computedRun = 0; adoptedRun = 0
            for ((i, t) in todo.withIndex()) {
                if (!isActive) break
                // laufend teilen: alle 50 Lieder Eigenes ablegen und übernehmen, was der PC inzwischen hat
                if (i > 0 && i % 50 == 0) { exportShared(); adoptShared(todo.drop(i).filter { !known(it) }) }
                if (known(t)) { done++; batchDone++; continue }
                Analysis.gate(heavy = true)
                if (!isActive) break
                val t0 = System.currentTimeMillis()
                val x = try { SoundPrints.decodeSamples(t.path, t.durationMs) } catch (e: Throwable) { null }
                put(t, x?.let { try { SoundFeel.compute(it) } catch (e: Throwable) { null } })
                computedRun++
                done++; batchDone++
                Analysis.pace(System.currentTimeMillis() - t0)
                if (dirty >= 40) save()
            }
            if (dirty > 0) save()
            exportShared()
            running = false
        }
        job?.invokeOnCompletion { running = false }
    }

    /** Für die Anzeige: Stand zählen. */
    fun count(ctx: Context) {
        load(ctx)
        Library.ensureLoaded(ctx)
        val all = Library.allTracks
        total = all.size; done = all.count { known(it) }
    }

    private fun root(): File = PlaylistFiles.root()
    private fun rel(path: String): String? { val r = root().path + "/"; return if (path.startsWith(r)) path.substring(r.length) else null }

    /** Profile der anderen Geräte übernehmen (gleicher Pfad im Sync-Ordner, gleiche Größe). */
    fun adoptShared(todo: List<Track>) {
        if (todo.isEmpty() || Store.syncMode != 1) return
        val dir = File(root(), ".musikplayer/feel")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") && f.name != Store.deviceId + ".txt" && !f.name.contains("sync-conflict") && seenShared[f.name] != f.lastModified() } ?: return
        val want = HashMap<String, Track>()
        for (t in todo) rel(t.path)?.let { want[it.lowercase()] = t }
        if (want.isEmpty()) return
        var n = 0
        for (f in files) try {
            f.bufferedReader().use { r ->
                if (r.readLine() != "V${SoundFeel.VERSION}") return@use
                r.forEachLine { l ->
                    val p = l.split('\t'); if (p.size < 3 || p[2].isEmpty()) return@forEachLine
                    val t = want[p[0].lowercase()] ?: return@forEachLine
                    if (t.size != p[1].toLongOrNull() || known(t)) return@forEachLine
                    SoundFeel.decode(p[2])?.let { map[t.path] = E(t.size, it); dirty++; n++ }
                }
            }
            seenShared[f.name] = f.lastModified()
        } catch (e: Exception) { }
        if (n > 0) { adoptedRun += n; TransferLog.add("Klangprofile vom anderen Gerät", n); if (dirty > 0) save() }
    }

    /** Eigene Profile in den Sync-Ordner legen (nur Lieder im gemeinsamen Ordner; nur wenn sich etwas geändert hat). */
    fun exportShared() {
        if (!sharedDirty || Store.syncMode != 1) return
        try {
            val dir = File(root(), ".musikplayer/feel").apply { mkdirs() }
            val f = File(dir, Store.deviceId + ".txt")
            val tmp = File(dir, f.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write("V${SoundFeel.VERSION}\n")
                for ((p, e) in map) { val r = rel(p) ?: continue; val enc = e.feel?.encode() ?: continue; w.write(r + "\t" + e.size + "\t" + enc + "\n") }
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            sharedDirty = false
        } catch (e: Exception) { }
    }

    /** Beim Abgleich: Neues vom anderen Gerät übernehmen und eigenes bereitstellen. */
    fun sync(ctx: Context) {
        load(ctx)
        adoptShared(Library.allTracks.filter { !known(it) })
        if (dirty > 0) save()
        exportShared()
    }

    /** Gespeicherte Änderungen der Klang-ID-Berechnung (dort mitberechnete Profile) sichern. */
    fun flush() { if (dirty > 0) save() }
}
