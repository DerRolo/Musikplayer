package de.musikplayer.desktop

import androidx.compose.runtime.getValue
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
 * Klangprofile der Lieder im Musikordner ([SoundFeel], gleiche Berechnung wie am Smartphone) – für die Vorschläge.
 * Neue Lieder bekommen ihr Profil mit der Klang-ID; ältere rechnet diese Aufgabe einmal nach.
 * Über den Sync-Ordner („.musikplayer/feel/<Gerät>.txt“) teilen sich PC und Smartphone die Arbeit: was eines berechnet hat,
 * übernimmt das andere (gleicher Pfad, gleiche Größe).
 */
object PcSoundFeels {
    private class E(val size: Long, val feel: SoundFeel.Feel?)

    private val map = ConcurrentHashMap<String, E>()
    private val file = File(Prefs.dir, "soundfeel.txt")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    @Volatile private var loaded = false
    @Volatile private var dirty = 0
    @Volatile private var sharedDirty = true

    var running by mutableStateOf(false)
        private set
    var batchTotal by mutableStateOf(0)
        private set
    var batchDone by mutableStateOf(0)
        private set
    /** In diesem Durchgang selbst berechnet bzw. vom Smartphone übernommen (für die gemeinsame Anzeige). */
    var computedRun by mutableStateOf(0)
        private set
    var adoptedRun by mutableStateOf(0)
        private set
    private val seenShared = ConcurrentHashMap<String, Long>()

    fun of(rel: String, size: Long): SoundFeel.Feel? { load(); return map[rel]?.takeIf { it.size == size }?.feel }
    fun of(t: PcTrack): SoundFeel.Feel? = of(t.rel, t.size)
    private fun known(t: PcTrack): Boolean = map[t.rel]?.size == t.size

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            if (!file.isFile) return
            file.bufferedReader().use { r ->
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
        val tmp = File(file.path + ".tmp")
        try {
            tmp.bufferedWriter().use { w ->
                w.write("V${SoundFeel.VERSION}\n")
                for ((p, e) in map) w.write(p + "\t" + e.size + "\t" + (e.feel?.encode() ?: "") + "\n")
            }
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            dirty = 0
        } catch (e: Exception) { tmp.delete() }
    }

    /** Ergebnis eintragen (null = ging nicht; wird dann nicht ständig neu versucht). */
    fun put(rel: String, size: Long, feel: SoundFeel.Feel?) {
        load()
        map[rel] = E(size, feel)
        dirty++; sharedDirty = true
        if (dirty >= 40) save()
    }

    /** Profil einer umbenannten/neu getaggten Datei übernehmen (gleicher Ton, anderer Pfad bzw. andere Größe). */
    fun carry(oldRel: String, newRel: String, size: Long) {
        load()
        val e = map[oldRel] ?: return
        if (e.feel != null && map[newRel]?.size != size) put(newRel, size, e.feel)
    }

    fun remap(from: String, to: String) { load(); map.remove(from)?.let { map[to] = it; dirty++; sharedDirty = true } }

    /** Fehlende Profile im Hintergrund berechnen – nach den Klang-IDs (die liefern das Profil neuer Lieder gleich mit). */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            running = true
            try {
                load()
                while (PcSoundPrints.running && isActive) delay(5_000)
                val tracks = PcLibrary.tracks
                adoptShared(tracks.filter { !known(it) })
                val todo = tracks.filter { !known(it) }.sortedWith(compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }))
                batchTotal = todo.size; batchDone = 0; computedRun = 0; adoptedRun = 0
                for ((i, t) in todo.withIndex()) {
                    if (!isActive) break
                    // laufend teilen: alle 50 Lieder Eigenes ablegen und übernehmen, was das Smartphone inzwischen hat
                    if (i > 0 && i % 50 == 0) { exportShared(); adoptShared(todo.drop(i).filter { !known(it) }) }
                    if (known(t)) { batchDone++; continue }
                    PcTasks.gate()
                    if (!isActive) break
                    val f = PcLibrary.fileOf(t)
                    val x = f?.let { try { PcSoundPrints.samples(it, t.durationMs) } catch (e: Throwable) { null } }
                    put(t.rel, t.size, x?.let { try { SoundFeel.compute(it) } catch (e: Throwable) { null } })
                    computedRun++
                    batchDone++
                }
                if (dirty > 0) save()
                exportShared()
            } finally { running = false }
        }
    }

    /** Profile vom anderen Gerät übernehmen (gleicher Pfad, gleiche Größe). */
    private fun adoptShared(todo: List<PcTrack>) {
        if (todo.isEmpty()) return
        val dir = PcShared.dir()?.let { File(it, "feel") } ?: return
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") && f.name != Prefs.pcId + ".txt" && !f.name.contains("sync-conflict") && seenShared[f.name] != f.lastModified() } ?: return
        val want = todo.associateBy { it.rel.lowercase() }
        var n = 0
        for (f in files) try {
            f.bufferedReader().use { r ->
                if (r.readLine() != "V${SoundFeel.VERSION}") return@use
                r.forEachLine { l ->
                    val p = l.split('\t'); if (p.size < 3 || p[2].isEmpty()) return@forEachLine
                    val t = want[p[0].lowercase()] ?: return@forEachLine
                    if (t.size != p[1].toLongOrNull() || known(t)) return@forEachLine
                    SoundFeel.decode(p[2])?.let { map[t.rel] = E(t.size, it); dirty++; n++ }
                }
            }
            seenShared[f.name] = f.lastModified()
        } catch (e: Exception) { }
        if (n > 0) { adoptedRun += n; TransferLog.add("Klangprofile vom Smartphone", n); save() }
    }

    /** Eigene Profile in den Sync-Ordner legen (nur wenn sich etwas geändert hat). */
    fun exportShared() {
        if (!sharedDirty) return
        val dir = PcShared.dir()?.let { File(it, "feel") } ?: return
        try {
            dir.mkdirs()
            val f = File(dir, Prefs.pcId + ".txt"); val tmp = File(dir, f.name + ".tmp")
            tmp.bufferedWriter().use { w ->
                w.write("V${SoundFeel.VERSION}\n")
                for ((p, e) in map) { val enc = e.feel?.encode() ?: continue; w.write(p + "\t" + e.size + "\t" + enc + "\n") }
            }
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            sharedDirty = false
        } catch (e: Exception) { }
    }

    /** Beim Abgleich (alle 30 s neu gelesen): Neues vom Smartphone übernehmen, eigenes bereitstellen. */
    fun sync() {
        load()
        adoptShared(PcLibrary.tracks.filter { !known(it) })
        if (dirty > 0) save()
        exportShared()
    }

    fun flush() { if (dirty > 0) save() }
}
