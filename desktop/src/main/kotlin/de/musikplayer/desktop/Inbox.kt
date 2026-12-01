package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * „Eingang“: neue Musik am PC in den Unterordner „Eingang“ des Musikordners legen. Syncthing lässt ihn aus (.stignore),
 * die App prüft jedes Lied per Klang-ID gegen die Bibliothek: Neues kommt sofort nach „Interpret\Album\“ und geht ans Handy,
 * Doppeltes wartet auf deine Entscheidung – das hält den Rest nicht auf. Entscheiden geht am PC und am Handy.
 * Nichts wird ohne dich gelöscht (Löschen = Windows-Papierkorb bzw. 30 Tage Syncthing-Papierkorb am Handy).
 */
object Inbox {
    const val NAME = "Eingang"

    /** Was mit einem doppelten Lied passieren soll. */
    enum class Act(val label: String) { REPLACE("Neue behalten, alte ersetzen"), BOTH("Beide behalten"), DISCARD("Neue verwerfen") }

    /** Eine Seite des Vergleichs (neue Datei oder vorhandenes Lied). */
    class Side(val file: File, val title: String, val artist: String, val album: String, val durationMs: Long, val size: Long, val cover: Boolean) {
        val ext: String get() = file.extension.lowercase()
        val lossless: Boolean get() = ext in setOf("flac", "wav", "alac", "aiff", "ape")
        /** geschätzte Qualität in kbit/s (aus Größe und Länge) */
        val kbps: Int get() = if (durationMs > 0) (size * 8 / durationMs).toInt() else 0
        /** Angaben vollständig: Titel, Interpret, Album, Cover (0–4) */
        val tagScore: Int get() = listOf(title.isNotBlank(), artist.isNotBlank(), album.isNotBlank(), cover).count { it }
        fun toJson(): JSONObject = JSONObject().put("name", file.name).put("folder", file.parentFile?.name ?: "").put("t", title).put("a", artist)
            .put("al", album).put("d", durationMs).put("s", size).put("kbps", kbps).put("ext", ext).put("cover", cover).put("tags", tagScore)
    }

    /** Empfehlung mit Grund; [group] für Filter, [sure] = eindeutig. */
    class Advice(val act: Act, val reason: String, val group: String, val sure: Boolean)

    /** Neues Lied, das es (wahrscheinlich) schon gibt – oder dessen Name schon vergeben ist ([old] null). */
    class Item(val key: String, val new: Side, val old: Side?, val oldTrack: PcTrack?, val how: String) {
        val advice: Advice by lazy { advise(this) }
        val artist: String get() = new.artist.ifBlank { old?.artist.orEmpty() }.ifBlank { "Unbekannter Interpret" }
        fun toJson(): JSONObject = JSONObject().put("key", key).put("how", how).put("new", new.toJson()).put("old", old?.toJson() ?: JSONObject.NULL)
            .put("act", advice.act.name).put("reason", advice.reason).put("group", advice.group).put("sure", advice.sure).put("artist", artist)
    }

    /** Filtergruppen in fester Reihenfolge (wie am Handy). */
    val GROUPS = listOf("Neue besser", "Vorhandene besser", "Gleichwertig", "Identisch", "Andere Version", "Name vergeben")

    var pending by mutableStateOf<List<Item>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var info by mutableStateOf<String?>(null)
        private set
    /** Wie viele beim letzten Prüfen sofort übernommen wurden (gehen schon ans Handy). */
    var lastMoved by mutableStateOf(0)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun dir(): File? = PcLibrary.dir?.let { File(it, NAME) }

    /** Ordner anlegen und für Syncthing ausschließen (.stignore im Musikordner). */
    fun ensure(): File? {
        val root = PcLibrary.dir ?: return null
        val d = File(root, NAME)
        try {
            d.mkdirs()
            val ign = File(root, ".stignore")
            val line = "/$NAME"
            val lines = if (ign.isFile) ign.readLines() else emptyList()
            if (lines.none { it.trim().equals(line, true) }) ign.writeText((lines + line).joinToString("\n") + "\n")
        } catch (e: Exception) { }
        return d
    }

    /**
     * „Sync“: Musikordner neu einlesen, Eingang prüfen, Syncthing sofort abgleichen lassen, Handy-Bibliothek neu holen.
     * Offene Entscheidungen im Eingang halten das nicht auf.
     */
    fun sync() {
        if (Activity.step != null) return
        Activity.result = null
        Activity.step = "Musikordner einlesen …"
        scope.launch(Dispatchers.IO) { try { PcShared.reload() } catch (e: Exception) { } }
        val before = PcLibrary.tracks.size
        val movedBefore = lastMoved
        PcLibrary.rescan {
            Activity.step = "Eingang prüfen …"
            check()
            scope.launch {
                while (busy) delay(500)
                Activity.step = "Syncthing prüft den Ordner …"
                if (Prefs.syncMode == 1) withContext(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
                PhoneLink.loadLibrary()
                delay(2500)
                var t = 0
                while (t < 60 && Activity.live?.state == "scanning") { delay(1000); t++ }
                val added = (PcLibrary.tracks.size - before).coerceAtLeast(0)
                val l = Activity.live
                val parts = listOfNotNull(
                    if (added > 0) "$added neue Lieder im Musikordner" else "nichts Neues im Musikordner",
                    if (lastMoved > 0 && lastMoved != movedBefore) "$lastMoved aus dem Eingang übernommen" else null,
                    if (Prefs.syncMode != 1) null else when {
                        l == null -> "Syncthing läuft nicht"
                        !l.connected -> "Handy nicht verbunden – geht rüber, sobald es da ist"
                        l.percent < 100 -> "überträgt noch ${l.phoneNeedItems} Dateien ans Handy"
                        else -> "Handy ist auf dem gleichen Stand"
                    },
                    if (pending.isNotEmpty()) "${pending.size} im Eingang warten auf dich" else null
                )
                Activity.result = "Fertig ${Activity.clock(System.currentTimeMillis())}: " + parts.joinToString(" · ")
                Activity.step = null
                PhoneLink.message = Activity.result
            }
        }
    }

    /** Läuft im Hintergrund, solange die App offen ist: alle 30 s schauen, ob etwas Neues im Eingang liegt. */
    private var watching = false
    fun startWatching() {
        if (watching) return
        watching = true
        scope.launch {
            delay(5000)
            ensure()
            loadSaved()
            while (true) {
                if (!busy && files().any { f -> pending.none { it.new.file == f } }) check()
                delay(30_000)
            }
        }
    }

    private fun files(): List<File> {
        val d = dir()?.takeIf { it.isDirectory } ?: return emptyList()
        return d.walkTopDown().maxDepth(6).filter { PcLibrary.isAudio(it) }.toList()
    }

    /** Eingang prüfen. */
    fun check() {
        if (busy) return
        ensure()
        busy = true
        scope.launch {
            // Klang-IDs der Bibliothek müssen fertig sein, sonst würde Doppeltes durchrutschen
            while (PcSoundPrints.running || PcLibrary.scanning) { info = "Warte auf Klang-IDs der Bibliothek …"; delay(1500) }
            val (moved, _) = withContext(Dispatchers.IO) { run() }
            busy = false
            info = null
            lastMoved = moved
            if (moved > 0) {
                PhoneLink.message = "$moved neue Lieder übernommen – gehen jetzt ans Handy"
                PcLibrary.rescan()
                if (Prefs.syncMode == 1) launch(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
            }
        }
    }

    private fun sideOf(f: File, t: PcTrack) = Side(f, t.title, t.artist, t.album, t.durationMs, f.length().takeIf { it > 0 } ?: t.size, LocalCovers.hasCover(f))

    private fun stamp(f: File) = "${f.length()}:${f.lastModified()}"

    /** (übernommen, wartet auf Entscheidung) */
    private fun run(): Pair<Int, Int> {
        val known = PcSoundPrints.known()
        val byKey = known.mapNotNull { (t, e) -> e.key?.let { it to t } }.toMap()
        val withFp = known.filter { it.second.fp.isNotEmpty() }
        val index = SoundId.Index(withFp.map { it.second.fp })
        val cache = saved.toMap()
        val out = ArrayList<Item>()
        var moved = 0
        val list = files()
        for ((i, f) in list.withIndex()) {
            info = "Eingang: ${i + 1} von ${list.size} prüfen"
            val already = pending.firstOrNull { it.new.file == f && it.key.endsWith(stamp(f)) }
            if (already != null) { out += already; continue }
            val tags = PcLibrary.readFile(f)
            val key = f.path + "|" + stamp(f)
            // schon einmal geprüft (z. B. vor dem Neustart): ohne neue Klang-ID weiter
            val c = cache[key]
            val dup: Pair<PcTrack?, String>? = if (c != null) {
                val old = c.first?.let { rel -> PcLibrary.tracks.firstOrNull { it.rel == rel } }
                if (c.first != null && old == null) null else old to c.second
            } else {
                val sk = SoundId.audioKey(f)
                val same = sk?.let { byKey[it] }
                if (same != null) same to "Gleiche Datei" else {
                    val fp = PcSoundPrints.fingerprint(f, tags.durationMs)
                    val m = if (fp.isNotEmpty()) index.best(fp) else null
                    if (m != null && m.likely) withFp[m.item].first to (if (m.sure) "Gleicher Klang" else "Klingt sehr ähnlich") else null
                }
            }
            if (dup != null && dup.first != null) {
                val ot = dup.first!!
                val of = PcLibrary.fileOf(ot)
                out += Item(key, sideOf(f, tags), of?.let { sideOf(it, ot) }, ot, dup.second)
                continue
            }
            val target = targetFor(f, tags) ?: continue
            if (target.exists()) { out += Item(key, sideOf(f, tags), null, null, "Name schon vergeben"); continue }
            if (move(f, target)) moved++
        }
        pending = out
        save()
        cleanEmpty()
        return moved to out.size
    }

    // ---------- gemerkt über Neustarts (Klang-IDs nicht nochmal berechnen) ----------

    private val file get() = File(Prefs.dir, "inbox.json")
    /** key → (rel des vorhandenen Liedes oder null, wie gefunden) */
    private val saved = HashMap<String, Pair<String?, String>>()

    private fun loadSaved() {
        try {
            if (!file.isFile) return
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); saved[o.getString("k")] = (o.optString("o").ifEmpty { null }) to o.optString("h") }
        } catch (e: Exception) { }
    }

    private fun save() {
        saved.clear()
        for (it in pending) saved[it.key] = it.oldTrack?.rel to it.how
        try {
            val a = JSONArray()
            for ((k, v) in saved) a.put(JSONObject().put("k", k).put("o", v.first ?: "").put("h", v.second))
            file.writeText(a.toString())
        } catch (e: Exception) { }
    }

    // ---------- Empfehlung ----------

    private fun fmtLen(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    /**
     * Was ist besser? Andere Länge → vermutlich andere Fassung (beide behalten). Gleiche Datei → neue weg.
     * Sonst Qualität (kbit/s, verlustfrei zählt am meisten), bei Gleichstand die vollständigeren Angaben (Titel, Interpret, Album, Cover).
     */
    fun advise(it: Item): Advice {
        val n = it.new
        val o = it.old ?: return Advice(Act.BOTH, "Anderes Lied mit gleichem Dateinamen – mit neuem Namen übernehmen", "Name vergeben", true)
        val diff = Math.abs(n.durationMs - o.durationMs)
        val longer = maxOf(n.durationMs, o.durationMs)
        if (diff > maxOf(15_000L, longer / 12)) return Advice(
            Act.BOTH, "Andere Länge (${fmtLen(n.durationMs)} / ${fmtLen(o.durationMs)}) – vermutlich andere Fassung", "Andere Version", false
        )
        if (it.how == "Gleiche Datei") return Advice(Act.DISCARD, "Genau dieselbe Aufnahme – schon vorhanden", "Identisch", true)
        val sure = it.how == "Gleicher Klang"
        val nq = if (n.lossless) maxOf(n.kbps, 900) else n.kbps
        val oq = if (o.lossless) maxOf(o.kbps, 900) else o.kbps
        val q = "${n.kbps} statt ${o.kbps} kbit/s"
        return when {
            nq >= oq * 1.15 && nq - oq >= 24 -> Advice(Act.REPLACE, "Neue klingt besser ($q)" + if (n.tagScore < o.tagScore) " – Angaben danach prüfen" else "", "Neue besser", sure)
            oq >= nq * 1.15 && oq - nq >= 24 -> Advice(Act.DISCARD, "Vorhandene klingt besser (${o.kbps} statt ${n.kbps} kbit/s)", "Vorhandene besser", sure)
            n.tagScore >= o.tagScore + 2 -> Advice(Act.REPLACE, "Gleiche Qualität, neue hat bessere Angaben/Cover", "Neue besser", sure)
            else -> Advice(Act.DISCARD, "Gleichwertig – vorhandene behalten spart Platz", "Gleichwertig", sure)
        }
    }

    // ---------- Entscheiden ----------

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trimEnd('.').ifBlank { "_" }

    /** Ziel wie in der Bibliothek üblich: „Interpret\Album\Datei“ bzw. „Interpret\Datei“. */
    private fun targetFor(f: File, t: PcTrack): File? {
        val root = PcLibrary.dir ?: return null
        val artist = t.artist.ifBlank { "Unbekannter Interpret" }
        val d = if (t.album.isNotBlank()) File(File(root, safe(artist)), safe(t.album)) else File(root, safe(artist))
        return File(d, f.name)
    }

    private fun move(f: File, to: File): Boolean = try {
        to.parentFile.mkdirs()
        Files.move(f.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE); true
    } catch (e: Exception) {
        try { Files.move(f.toPath(), to.toPath()); true } catch (e2: Exception) { false }
    }

    private fun cleanEmpty() {
        val d = dir() ?: return
        d.walkBottomUp().filter { it.isDirectory && it != d }.forEach { if (it.listFiles()?.isEmpty() == true) it.delete() }
    }

    private fun trash(f: File): Boolean = try {
        if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) java.awt.Desktop.getDesktop().moveToTrash(f)
        else f.delete()
    } catch (e: Exception) { false }

    private fun rel(f: File): String? {
        val root = PcLibrary.dir ?: return null
        return try { f.canonicalFile.relativeTo(root.canonicalFile).path.replace('\\', '/') } catch (e: Exception) { null }
    }

    /**
     * Neue behalten, alte ersetzen. Gleiche Endung: die neue landet genau am Platz der alten – für Syncthing und das Handy
     * ist das eine Änderung, keine Löschung, Playlists und Höranzahl bleiben. Andere Endung: Playlists (Dateien und am Handy) umschreiben.
     * Die alte Datei kommt in den Windows-Papierkorb.
     */
    private fun replaceFile(it: Item): String? {
        val oldT = it.oldTrack ?: return "Vorhandenes Lied nicht gefunden"
        val old = PcLibrary.fileOf(oldT) ?: return "Vorhandenes Lied nicht gefunden"
        val to = File(old.parentFile, old.nameWithoutExtension + "." + it.new.file.extension)
        val sameName = to.canonicalPath.equals(old.canonicalPath, true)
        // erst die neue danebenlegen, dann tauschen – so ist der Platz nie leer
        val tmp = File(old.parentFile, ".mp-neu-" + System.nanoTime() + "." + it.new.file.extension)
        if (!move(it.new.file, tmp)) return "Verschieben ging nicht"
        if (!trash(old)) { move(tmp, it.new.file); return "Alte Datei ließ sich nicht löschen" }
        if (!move(tmp, to)) return "Verschieben ging nicht"
        if (!sameName) {
            val from = rel(old); val now = rel(to)
            if (from != null && now != null) remapPlaylists(from, now)
        }
        return null
    }

    /**
     * Playlist-Dateien im Ordner „Playlists“ auf den neuen Pfad umschreiben; in den gemeinsamen Daten vermerken (das Handy
     * übernimmt Angaben und Höranzahl dann auch ohne Verbindung); ist das Handy verbunden, dort direkt auch.
     */
    fun remapPlaylists(fromRel: String, toRel: String) {
        PcShared.recordMove(fromRel, toRel)
        LocalPlays.rekey(fromRel, toRel)
        val dir = PcPlaylists.dir() ?: return
        dir.listFiles { f -> f.extension.lowercase() in setOf("m3u8", "m3u") }?.forEach { f ->
            try {
                val text = f.readText()
                val oldLine = "../$fromRel"
                if (text.lines().any { it.trim().equals(oldLine, true) }) {
                    f.writeText(text.lines().joinToString("\n") { if (it.trim().equals(oldLine, true)) "../$toRel" else it })
                }
            } catch (e: Exception) { }
        }
        remaps += fromRel to toRel
        sendRemaps()
    }

    /** Umbenennungen, die das Handy noch übernehmen soll (Playlists, Höranzahl …). */
    private val remaps = ArrayList<Pair<String, String>>()

    fun sendRemaps() {
        if (remaps.isEmpty() || !PhoneLink.connected) return
        val list = remaps.toList()
        val arr = JSONArray(); list.forEach { (a, b) -> arr.put(JSONObject().put("from", a).put("to", b)) }
        PhoneLink.act("remap") { put("items", arr) }
        remaps.removeAll(list.toSet())
    }

    /** Eine Entscheidung ausführen (ohne neu einzulesen – das macht [decide] am Ende einmal). */
    private fun apply(it: Item, act: Act): String? = when (act) {
        Act.DISCARD -> if (trash(it.new.file)) null else "Ließ sich nicht löschen"
        Act.REPLACE -> replaceFile(it)
        Act.BOTH -> {
            val base = targetFor(it.new.file, PcLibrary.readFile(it.new.file))
            if (base == null) "Kein Musikordner" else {
                var to: File = base; var n = 2
                while (to.exists()) { to = File(base.parentFile, base.nameWithoutExtension + " ($n)." + base.extension); n++ }
                if (move(it.new.file, to)) null else "Verschieben ging nicht"
            }
        }
    }

    /** Entscheidungen ausführen – eine oder viele auf einmal; [acts] null = jeweils die Empfehlung. */
    fun decide(items: List<Item>, acts: Map<String, Act>? = null) {
        if (items.isEmpty()) return
        scope.launch {
            busy = true
            var ok = 0; var fail: String? = null
            val done = HashSet<String>()
            withContext(Dispatchers.IO) {
                for ((i, it) in items.withIndex()) {
                    info = "Übernehme ${i + 1} von ${items.size} …"
                    val err = apply(it, acts?.get(it.key) ?: it.advice.act)
                    if (err == null) { ok++; done += it.key } else fail = err
                }
            }
            pending = pending.filter { it.key !in done }
            save()
            cleanEmpty()
            busy = false; info = null
            PhoneLink.message = if (fail == null) (if (ok == 1) "Erledigt" else "$ok erledigt") else "$ok erledigt – $fail"
            Preview.stop()
            PcLibrary.rescan()
            if (Prefs.syncMode == 1) launch(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
        }
    }

    fun byKey(k: String) = pending.firstOrNull { it.key == k }

    fun openFolder() { ensure()?.let { try { java.awt.Desktop.getDesktop().open(it) } catch (e: Exception) { } } }

    // ---------- fürs Handy (über /pc/inbox) ----------

    fun listJson(): JSONObject {
        val a = JSONArray(); pending.forEachIndexed { i, it -> a.put(it.toJson().put("i", i)) }
        return JSONObject().put("busy", busy).put("info", info ?: "").put("items", a)
    }

    /** Datei zum Probehören: which = "new" | "old". */
    fun fileFor(key: String, which: String): File? = byKey(key)?.let { if (which == "old") it.old?.file else it.new.file }
}
