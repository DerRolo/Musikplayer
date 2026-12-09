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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * „_Eingang“: neue Musik am PC in den Unterordner „_Eingang“ des Musikordners legen (der Unterstrich hält ihn in der Ordnerliste ganz oben). Syncthing lässt ihn aus (.stignore),
 * die App prüft jedes Lied per Klang-ID gegen die Bibliothek: Neues kommt sofort nach „Interpret\Album\“ und geht ans Handy,
 * Doppeltes wartet auf deine Entscheidung – das hält den Rest nicht auf. Entscheiden geht am PC und am Handy.
 * Nichts wird ohne dich gelöscht (Löschen = Windows-Papierkorb bzw. 30 Tage Syncthing-Papierkorb am Handy).
 */
object Inbox {
    const val NAME = "_Eingang"
    /** So hieß der Ordner früher – wird beim Start in „_Eingang“ umbenannt. */
    private const val LEGACY = "Eingang"

    /** Was mit einem doppelten Lied passieren soll. */
    enum class Act(val label: String, val done: String) {
        REPLACE("Neue behalten, alte ersetzen", "ersetzt"), BOTH("Beide behalten", "übernommen"), DISCARD("Neue verwerfen", "verworfen")
    }

    /** Eine Seite des Vergleichs (neue Datei oder vorhandenes Lied). */
    class Side(val file: File, val title: String, val artist: String, val album: String, val genre: String, val durationMs: Long, val size: Long, val cover: Boolean) {
        val ext: String get() = file.extension.lowercase()
        val lossless: Boolean get() = ext in setOf("flac", "wav", "alac", "aiff", "ape")
        /** geschätzte Qualität in kbit/s (aus Größe und Länge) */
        val kbps: Int get() = if (durationMs > 0) (size * 8 / durationMs).toInt() else 0
        /** Angaben vollständig: Titel, Interpret, Album, Cover (0–4) */
        val tagScore: Int get() = listOf(title.isNotBlank(), artist.isNotBlank(), album.isNotBlank(), cover).count { it }
        fun toJson(): JSONObject = JSONObject().put("name", file.name).put("folder", file.parentFile?.name ?: "").put("t", title).put("a", artist)
            .put("al", album).put("g", genre).put("d", durationMs).put("s", size).put("kbps", kbps).put("ext", ext).put("cover", cover).put("tags", tagScore)
    }

    /** Empfehlung mit Grund; [group] für Filter, [sure] = eindeutig. */
    class Advice(val act: Act, val reason: String, val group: String, val sure: Boolean)

    /** Neues Lied, das es (wahrscheinlich) schon gibt – oder dessen Name schon vergeben ist ([old] null). */
    class Item(
        val key: String, val new: Side, val old: Side?, val oldTrack: PcTrack?, val how: String,
        /** Klang-ID der neuen Datei (schon im Eingang berechnet) – wird übernommen, wenn sie in die Bibliothek kommt */
        val fp: IntArray = IntArray(0), val sKey: String? = null
    ) {
        val advice: Advice by lazy { advise(this) }
        /** Warum es beim letzten Versuch nicht ging (null = nichts) */
        var failure by mutableStateOf<String?>(null)
        val artist: String get() = new.artist.ifBlank { old?.artist.orEmpty() }.ifBlank { "Unbekannter Interpret" }
        fun toJson(): JSONObject = JSONObject().put("key", key).put("how", how).put("new", new.toJson()).put("old", old?.toJson() ?: JSONObject.NULL)
            .put("act", advice.act.name).put("reason", advice.reason).put("group", advice.group).put("sure", advice.sure).put("artist", artist)
            .put("failure", failure ?: "")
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

    /**
     * Sperre: Der Eingang wird nicht von selbst in die Bibliothek eingepflegt, bevor es bestätigt ist.
     * null = noch nicht gefragt, true = erlaubt (bis zum Neustart), false = „Lass mal“.
     * Gefragt wird erst, wenn die Version von Handy und PC geprüft und gleich ist (oder das Handy nicht erreichbar ist – mit Hinweis).
     */
    var allow by mutableStateOf<Boolean?>(null)
        private set
    var askText by mutableStateOf<String?>(null)
        private set

    fun answerAsk(yes: Boolean) {
        askText = null
        allow = yes
        if (yes) check()
    }

    /** Wie viele Entscheidungen noch erledigt werden (laufen im Hintergrund, die Liste ist sofort frei zum Weiterklicken). */
    var working by mutableStateOf(0)
        private set
    /** Rückmeldung nach dem Erledigen („✓ 3 ersetzt · 2 verworfen“) – groß im Eingang zu sehen. */
    var status by mutableStateOf<String?>(null)
        private set
    var statusOk by mutableStateOf(true)
        private set

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun dir(): File? = PcLibrary.dir?.let { File(it, NAME) }

    /** Ordner anlegen und für Syncthing ausschließen (.stignore im Musikordner). */
    fun ensure(): File? {
        val root = PcLibrary.dir ?: return null
        val d = File(root, NAME)
        try {
            // alter Name „Eingang“ → „_Eingang“ (steht in der Ordnerliste ganz oben); Reste werden hineingeschoben
            val legacy = File(root, LEGACY)
            if (legacy.isDirectory) {
                if (!d.exists()) legacy.renameTo(d)
                else legacy.listFiles()?.forEach { f -> try { Files.move(f.toPath(), File(d, f.name).toPath()) } catch (e: Exception) { } }
                if (legacy.isDirectory && legacy.listFiles()?.isEmpty() == true) legacy.delete()
            }
            d.mkdirs()
            val ign = File(root, ".stignore")
            // beide Namen für Syncthing ausschließen: der alte, falls noch etwas darin liegt
            val wanted = listOf("/$NAME") + (if (File(root, LEGACY).isDirectory) listOf("/$LEGACY") else emptyList())
            val lines = if (ign.isFile) ign.readLines() else emptyList()
            val missing = wanted.filter { w -> lines.none { it.trim().equals(w, true) } }
            if (missing.isNotEmpty()) ign.writeText((lines + missing).joinToString("\n") + "\n")
        } catch (e: Exception) { }
        return d
    }

    /**
     * „Sync“: Musikordner neu einlesen, Eingang prüfen, Syncthing sofort abgleichen lassen, Handy-Bibliothek neu holen.
     * Offene Entscheidungen im Eingang halten das nicht auf.
     */
    fun sync(fromPeer: Boolean = false) {
        if (Activity.step != null) return
        PhoneLink.syncBlock()?.let { Activity.result = it; return }
        if (!fromPeer && !PhoneLink.connected) {
            val txt = "Smartphone nicht verbunden – Synchronisation nicht möglich"
            Activity.result = txt
            scope.launch { delay(10_000); if (Activity.result == txt && Activity.step == null) Activity.result = null }
            return
        }
        // Wir lösen aus: erst das Handy fragen (es sagt bei eingeschalteter Automatik sofort zu)
        if (!fromPeer && Prefs.syncMode == 1 && PhoneLink.connected) {
            Activity.result = null
            Activity.step = "Wartet auf Bestätigung am Smartphone …"
            SyncAuto.phoneAnswer = null
            PhoneLink.act("syncask")
            scope.launch {
                // Bei eingeschalteter Automatik sagt das Smartphone sofort zu; sonst zeigt es eine Frage (55 s) – so lange warten, nicht länger
                var t = 0
                while (t < 60 && SyncAuto.phoneAnswer == null) { delay(1000); t++; if (t == 8) Activity.step = "Wartet auf Bestätigung am Smartphone … (höchstens 1 Minute)" }
                val a = SyncAuto.phoneAnswer
                Activity.step = null
                if (a == true) doSync(true)
                else {
                    val txt = if (a == false) "Smartphone hat abgelehnt – nicht synchronisiert" else "Nicht bestätigt – Synchronisation abgebrochen"
                    AppLog.i("Sync", "Anfrage ans Smartphone: " + if (a == false) "abgelehnt" else "keine Antwort in 60 s – abgebrochen")
                    Activity.result = txt
                    delay(10_000); if (Activity.result == txt && Activity.step == null) Activity.result = null
                }
            }
            return
        }
        doSync(fromPeer)
    }

    private fun doSync(fromPeer: Boolean) {
        if (!fromPeer || allow == null) { allow = true; askText = null } // von Hand ausgelöst = bestätigt (Versionen sind oben geprüft)
        Activity.prep = true
        SyncAuto.begin(fromPeer)
        Activity.result = null
        Activity.step = "Musikordner einlesen …"
        scope.launch(Dispatchers.IO) { try { PcShared.reload() } catch (e: Exception) { } }
        val before = PcLibrary.tracks.size
        val movedBefore = lastMoved
        PcLibrary.rescan {
            Activity.step = "Eingang prüfen …"
            check()
            scope.launch {
                // Der Eingang kann auf Klang-IDs warten – die Synchronisation höchstens 2 Minuten (er prüft danach im Hintergrund weiter)
                val until = System.currentTimeMillis() + 120_000
                while (busy && System.currentTimeMillis() < until) delay(500)
                if (busy) AppLog.i("Sync", "Eingang noch nicht fertig – Synchronisation läuft trotzdem weiter")
                Activity.step = "Syncthing prüft den Ordner …"
                if (Prefs.syncMode == 1) withContext(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
                PhoneLink.loadLibrary()
                delay(2500)
                var t = 0
                while (t < 60 && Activity.live?.state == "scanning") { delay(1000); t++ }
                var syncOk = false
                Activity.prep = false
                if (Prefs.syncMode == 1) { Activity.step = "Gleicht mit dem Smartphone ab …"; syncOk = SyncAuto.waitIdle(); SyncAuto.finish(syncOk) } else SyncAuto.finish(false)
                val added = (PcLibrary.tracks.size - before).coerceAtLeast(0)
                val l = Activity.live
                val parts = listOfNotNull(
                    if (added > 0) "$added neue Lieder im Musikordner" else "nichts Neues im Musikordner",
                    if (lastMoved > 0 && lastMoved != movedBefore) "$lastMoved aus dem Eingang übernommen" else null,
                    if (Prefs.syncMode != 1) null else when {
                        l == null -> "Syncthing läuft nicht"
                        syncOk -> "Smartphone ist auf dem gleichen Stand"   // Syncthing ruht danach – das ist keine Trennung
                        !l.connected && !PhoneLink.connected -> "Smartphone nicht verbunden – geht rüber, sobald es da ist"
                        !l.connected -> "Dateiabgleich ruht – startet mit „Jetzt synchronisieren“"
                        l.percent < 100 -> "überträgt noch ${l.phoneNeedItems} Dateien ans Smartphone"
                        else -> "Smartphone ist auf dem gleichen Stand"
                    },
                    if (pending.isNotEmpty()) "${pending.size} im Eingang warten auf dich" else null
                )
                // Ruht Syncthing nur (nicht verbunden, Smartphone aber da), ist das kein Fehlschlag – neutral melden, nicht doppelt
                val rests = Prefs.syncMode == 1 && l != null && !l.connected && PhoneLink.connected
                val head = when { Prefs.syncMode != 1 -> "Fertig"; syncOk -> "Abgeglichen ✓"; SyncAuto.stoppedByUser -> "Gestoppt – Übertragenes ist übernommen, der Rest folgt beim nächsten Sync"; rests -> "Geprüft"; else -> "Nicht fertig geworden" }
                Activity.resultBad = Prefs.syncMode == 1 && !syncOk && !rests && !SyncAuto.stoppedByUser
                Activity.result = head + " · " + Activity.clock(System.currentTimeMillis()) + ": " +
                    parts.filter { !(rests && it.startsWith("Dateiabgleich ruht")) }.joinToString(" · ")
                TransferLog.note("Synchronisieren: " + Activity.result)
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
            var round = 0
            while (true) {
                FastSync.push()
                // Synchronisations-Prüfung nur jede zweite Runde (≈ 1 Minute), der Eingang wird alle 30 s geprüft
                if (round++ % 2 == 0) SyncAuto.tick()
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
        if (allow != true) {
            if (allow == null && askText == null && files().isNotEmpty()) {
                val st = PhoneLink.phoneRaw
                if (PhoneLink.connected && st != null && st.ver != BuildInfo.VERSION) {
                    info = "Eingang wartet: Version nicht aktuell (Smartphone ${st.ver.ifEmpty { "alt" }}, PC ${BuildInfo.VERSION}) – erst beide aktualisieren"
                    return
                }
                val n = files().size
                askText = if (PhoneLink.connected && st != null)
                    "Im Eingang liegen $n Dateien. Smartphone und PC haben die gleiche Version (${BuildInfo.VERSION}). Neue Lieder jetzt prüfen und in die Bibliothek übernehmen? Sie gehen danach ans Smartphone."
                else
                    "Im Eingang liegen $n Dateien. Das Smartphone ist gerade nicht erreichbar, seine Version ist unbekannt. Trotzdem übernehmen? Die Lieder gehen ans Smartphone, sobald es wieder da ist."
            }
            return
        }
        ensure()
        busy = true
        scope.launch {
            // Klang-IDs der Bibliothek müssen fertig sein, sonst würde Doppeltes durchrutschen
            // (im Schnell-Sync nicht warten: dann zählen Dateiname und Titel statt Klang)
            while ((PcSoundPrints.running && !Prefs.fastSync) || PcLibrary.scanning) { info = "Warte auf Klang-IDs der Bibliothek …"; delay(1500) }
            val (moved, _) = withContext(Dispatchers.IO) { run() }
            busy = false
            info = null
            lastMoved = moved
            if (moved > 0) {
                PhoneLink.message = "$moved neue Lieder übernommen – gehen jetzt ans Smartphone"
                PcLibrary.rescan()
                if (Prefs.syncMode == 1) launch(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
            }
        }
    }

    private fun sideOf(f: File, t: PcTrack, genre: String = PcLibrary.genreOf(f)) =
        Side(f, t.title, t.artist, t.album, genre, t.durationMs, f.length().takeIf { it > 0 } ?: t.size, LocalCovers.hasCover(f))

    /** Genre eines vorhandenen Liedes: selbst gesetzt (gemeinsame Daten) vor dem Tag in der Datei. */
    private fun oldSideOf(f: File, t: PcTrack) = sideOf(f, t, PcShared.of(t.rel)?.genres?.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: PcLibrary.genreOf(f))

    private fun nameKey(t: PcTrack): String =
        if (t.artist.isBlank() || t.title.isBlank()) "" else (t.artist + "|" + t.title).lowercase().filter { it.isLetterOrDigit() || it == '|' }

    private fun stamp(f: File) = "${f.length()}:${f.lastModified()}"

    /** Neues Lied ohne Doppeltes: wohin, mit welcher Klang-ID. */
    private class Plan(val file: File, val to: File, val key: String?, val fp: IntArray, val size: Long, val modified: Long)

    /** (übernommen, wartet auf Entscheidung) */
    private fun run(): Pair<Int, Int> {
        // Schnell-Sync: keine Klang-ID vor dem Übernehmen – Doppeltes erkennt dann nur Datei, Dateiname und Titel + Länge
        val fast = Prefs.fastSync
        val known = PcSoundPrints.known()
        val byKey = known.mapNotNull { (t, e) -> e.key?.let { it to t } }.toMap()
        val withFp = known.filter { it.second.fp.isNotEmpty() }
        val index = SoundId.Index(withFp.map { it.second.fp })
        val byName = if (fast) PcLibrary.tracks.groupBy { nameKey(it) }.filterKeys { it.isNotEmpty() } else emptyMap()
        val cache = saved.toMap()
        val out = ArrayList<Item>()
        val plan = ArrayList<Plan>()
        val planned = HashSet<String>()
        var moved = 0
        val list = files()
        for ((i, f) in list.withIndex()) {
            info = "Eingang: ${i + 1} von ${list.size} prüfen" + if (fast) "" else " · Klang-ID"
            val key = f.path + "|" + stamp(f)
            if (key in inFlight) continue // wird gerade im Hintergrund erledigt
            val already = pending.firstOrNull { it.new.file == f && it.key.endsWith(stamp(f)) }
            if (already != null) { out += already; continue }
            val tags = PcLibrary.readFile(f)
            // schon einmal geprüft (z. B. vor dem Neustart): ohne neue Klang-ID weiter
            val c = cache[key]
            var sk: String? = null
            var fp = IntArray(0)
            val dup: Pair<PcTrack?, String>? = if (c != null) {
                val old = c.first?.let { rel -> PcLibrary.tracks.firstOrNull { it.rel == rel } }
                if (c.first != null && old == null) null else old to c.second
            } else {
                sk = SoundId.audioKey(f)
                val same = sk?.let { byKey[it] }
                if (same != null) same to "Gleiche Datei"
                else if (fast) byName[nameKey(tags)]?.firstOrNull { Math.abs(it.durationMs - tags.durationMs) <= 3000 }?.let { it to "Gleicher Titel" }
                else {
                    fp = PcSoundPrints.fingerprint(f, tags.durationMs)
                    val m = if (fp.isNotEmpty()) index.best(fp) else null
                    if (m != null && m.likely) withFp[m.item].first to (if (m.sure) "Gleicher Klang" else "Klingt sehr ähnlich") else null
                }
            }
            if (dup != null && dup.first != null) {
                val ot = dup.first!!
                val of = PcLibrary.fileOf(ot)
                out += Item(key, sideOf(f, tags), of?.let { oldSideOf(it, ot) }, ot, dup.second, fp, sk)
                continue
            }
            val target = targetFor(f, tags) ?: continue
            if (target.exists() || !planned.add(target.path.lowercase())) { out += Item(key, sideOf(f, tags), null, null, "Name schon vergeben", fp, sk); continue }
            if (fast) { if (moveRetry(f, target)) moved++ }
            else plan += Plan(f, target, sk, fp, f.length(), f.lastModified())
        }
        // Erst die Klang-IDs ablegen (auch fürs Handy), dann die Dateien in die Bibliothek – so hat jedes Lied seine ID, bevor Syncthing es weitergibt
        if (plan.isNotEmpty()) {
            for (p in plan) rel(p.to)?.let { PcSoundPrints.adopt(it, p.size, p.modified, p.key, p.fp) }
            PcSoundPrints.flushShared()
            for ((i, p) in plan.withIndex()) {
                info = "Eingang: ${i + 1} von ${plan.size} in die Bibliothek"
                if (moveRetry(p.file, p.to)) moved++
            }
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

    /** Verschieben mit ein paar Wiederholungen – Windows gibt eine Datei manchmal erst nach einem Moment frei (z. B. nach dem Probehören). */
    private fun moveRetry(f: File, to: File): Boolean {
        repeat(6) { n -> if (move(f, to)) return true; if (!f.exists()) return false; Thread.sleep(300L + n * 150L) }
        return false
    }

    /** In den Papierkorb (ohne Windows-Fenster, mit Wiederholungen); gibt zurück, was nicht ging. */
    private fun trashAll(files: List<File>): List<File> {
        var left = files
        repeat(3) { left = Recycle.send(left); if (left.isEmpty()) return left; Thread.sleep(700) }
        return left
    }

    private fun rel(f: File): String? {
        val root = PcLibrary.dir ?: return null
        return try { f.canonicalFile.relativeTo(root.canonicalFile).path.replace('\\', '/') } catch (e: Exception) { null }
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

    // ---------- Entscheiden: sofort aus der Liste, erledigt wird im Hintergrund ----------

    private val queue = ConcurrentLinkedQueue<Pair<Item, Act>>()
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val workCount = AtomicInteger(0)
    private val lock = Any()
    private var workerOn = false
    private val tally = HashMap<Act, Int>()
    private val failedItems = ArrayList<Item>()

    private class Step(val item: Item, val act: Act) {
        var to: File? = null; var tmp: File? = null; var old: File? = null; var err: String? = null
    }

    /**
     * Entscheidungen ausführen – eine oder viele; [acts] null = jeweils die Empfehlung. Die Lieder verschwinden sofort aus der Liste,
     * damit man weiterklicken kann; erledigt wird im Hintergrund (Probehören wird dafür beendet, gesperrte Dateien werden nochmal versucht).
     */
    fun decide(items: List<Item>, acts: Map<String, Act>? = null) {
        val take = items.filter { inFlight.add(it.key) }
        if (take.isEmpty()) return
        for (item in take) { item.failure = null; queue.add(item to (acts?.get(item.key) ?: item.advice.act)) }
        pending = pending.filter { p -> take.none { it.key == p.key } }
        status = null
        working = workCount.addAndGet(take.size)
        startWorker()
    }

    private fun startWorker() {
        synchronized(lock) { if (workerOn) return; workerOn = true }
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val chunk = ArrayList<Pair<Item, Act>>()
                    while (chunk.size < 40) chunk += (queue.poll() ?: break)
                    if (chunk.isEmpty()) {
                        synchronized(lock) { if (queue.isEmpty()) { workerOn = false; return@launch } }
                        continue
                    }
                    try { process(chunk) } catch (e: Throwable) {
                        for ((item, _) in chunk) { inFlight.remove(item.key); item.failure = e.message ?: "Ging nicht"; failedItems += item }
                    }
                    working = workCount.addAndGet(-chunk.size)
                    if (queue.isEmpty()) finishBatch()
                }
            } catch (e: Throwable) { synchronized(lock) { workerOn = false } }
        }
    }

    /** Einen Schub erledigen: planen → Klang-IDs ablegen → Papierkorb in einem Rutsch → fertig machen. */
    private fun process(chunk: List<Pair<Item, Act>>) {
        Preview.release() // Probehören gibt die Datei frei, sonst „ließ sich nicht verschieben“
        val steps = chunk.map { (item, act) -> Step(item, act) }
        val bin = ArrayList<File>()
        // 1. planen
        for (s in steps) {
            val item = s.item
            when (s.act) {
                Act.DISCARD -> bin += item.new.file
                Act.BOTH -> {
                    val tg = PcLibrary.readFile(item.new.file)
                    var base = targetFor(item.new.file, tg)
                    // Name schon vergeben, aber anderes Lied: erst „Interpret - Titel“, erst dann nummerieren
                    if (base != null && base.exists() && tg.title.isNotBlank()) {
                        val nice = safe(listOfNotNull(tg.artist.takeIf { a -> a.isNotBlank() }, tg.title).joinToString(" - ")) + "." + item.new.file.extension
                        val alt = File(base.parentFile, nice)
                        if (!alt.exists()) base = alt
                    }
                    if (base == null) { s.err = "Kein Musikordner"; continue }
                    var to: File = base; var n = 2
                    while (to.exists()) { to = File(base.parentFile, base.nameWithoutExtension + " ($n)." + base.extension); n++ }
                    s.to = to
                }
                Act.REPLACE -> {
                    val old = item.oldTrack?.let { PcLibrary.fileOf(it) }
                    if (old == null) { s.err = "Vorhandenes Lied nicht gefunden"; continue }
                    val to = File(old.parentFile, old.nameWithoutExtension + "." + item.new.file.extension)
                    if (!to.canonicalPath.equals(old.canonicalPath, true) && to.exists()) { s.err = "Name schon vergeben"; continue }
                    s.old = old; s.to = to
                    s.tmp = File(old.parentFile, ".mp-neu-" + System.nanoTime() + "." + item.new.file.extension)
                }
            }
        }
        // 2. Klang-ID der neuen Dateien eintragen und fürs Handy ablegen (bevor sie in die Bibliothek kommen)
        for (s in steps) {
            if (s.err != null) continue
            val to = s.to ?: continue
            val r = rel(to) ?: continue
            PcSoundPrints.adopt(r, s.item.new.size, s.item.new.file.lastModified(), s.item.sKey, s.item.fp)
        }
        PcSoundPrints.flushShared()
        // 3. Ersetzen: die neue erst neben die alte legen, dann tauschen – so ist der Platz nie leer
        for (s in steps) {
            if (s.err != null || s.act != Act.REPLACE) continue
            if (moveRetry(s.item.new.file, s.tmp!!)) bin += s.old!! else s.err = "Verschieben ging nicht (Datei gesperrt?)"
        }
        // 4. Papierkorb – alles in einem Rutsch, ohne Windows-Fenster
        val failedBin = trashAll(bin).map { it.path.lowercase() }.toSet()
        // 5. abschließen
        for (s in steps) {
            if (s.err != null) continue
            val item = s.item
            when (s.act) {
                Act.DISCARD -> if (item.new.file.path.lowercase() in failedBin) s.err = "Ließ sich nicht löschen"
                Act.BOTH -> if (!moveRetry(item.new.file, s.to!!)) s.err = "Verschieben ging nicht (Datei gesperrt?)"
                Act.REPLACE -> {
                    val old = s.old!!; val tmp = s.tmp!!; val to = s.to!!
                    if (old.path.lowercase() in failedBin) { moveRetry(tmp, item.new.file); s.err = "Alte Datei ließ sich nicht löschen" }
                    else if (!moveRetry(tmp, to)) s.err = "Neue Datei ließ sich nicht an den Platz legen (liegt als ${tmp.name} im Ordner)"
                    // andere Endung: Playlists (Dateien und am Handy) auf den neuen Pfad umschreiben
                    else if (!to.canonicalPath.equals(old.canonicalPath, true)) { val a = rel(old); val b = rel(to); if (a != null && b != null) remapPlaylists(a, b) }
                }
            }
        }
        for (s in steps) {
            inFlight.remove(s.item.key)
            val err = s.err
            if (err == null) tally[s.act] = (tally[s.act] ?: 0) + 1
            else { s.item.failure = err; failedItems += s.item }
        }
    }

    /** Alles erledigt: Rückmeldung, Liste speichern, Bibliothek neu einlesen, Syncthing anstoßen. */
    private fun finishBatch() {
        val failed = failedItems.toList(); failedItems.clear()
        if (failed.isNotEmpty()) pending = pending + failed.filter { it.new.file.exists() }
        save()
        cleanEmpty()
        val parts = Act.values().mapNotNull { a -> tally[a]?.let { n -> "$n ${a.done}" } }
        tally.clear()
        val text = (if (parts.isEmpty()) "" else "✓ " + parts.joinToString(" · ")) +
            (if (failed.isEmpty()) "" else (if (parts.isEmpty()) "" else "  ·  ") + "⚠ ${failed.size} ging nicht: ${failed.first().failure}")
        statusOk = failed.isEmpty()
        status = text
        PhoneLink.message = text
        PcLibrary.rescan()
        if (Prefs.syncMode == 1) Syncthing.rescan(PcLibrary.dir?.path)
        val mine = text
        scope.launch { delay(15_000); if (status == mine && working == 0) status = null }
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

/**
 * Schnell-Sync: neue Lieder gehen ans Handy, ohne vorher eine Klang-ID zu bekommen (wird später nachgeholt).
 * Der Schalter gilt am PC und am Handy gleich: wer umschaltet, fragt das andere Gerät – dort erscheint eine Bestätigung.
 */
object FastSync {
    /** Das Handy möchte umschalten und wartet auf deine Antwort (true = einschalten, false = ausschalten, null = nichts offen). */
    var ask by mutableStateOf<Boolean?>(null)
    /** Rückmeldung vom Handy („Handy hat Schnell-Sync übernommen“). */
    var note by mutableStateOf<String?>(null)

    /** Am PC umgeschaltet: speichern und dem Handy melden (ist es nicht da, später beim nächsten Kontakt). */
    fun set(on: Boolean) {
        Prefs.fastSync = on; Prefs.fastSyncUnsent = true; Prefs.save()
        note = null
        push()
    }

    fun push() {
        if (!Prefs.fastSyncUnsent || !PhoneLink.connected) return
        Prefs.fastSyncUnsent = false; Prefs.save()
        PhoneLink.act("fastsync") { put("on", Prefs.fastSync) }
    }

    /** Antwort auf die Frage vom Handy. */
    fun answer(accept: Boolean) {
        val on = ask ?: return
        ask = null
        if (accept) { Prefs.fastSync = on; Prefs.fastSyncUnsent = false; Prefs.save() }
        PhoneLink.act("fastsync") { put("on", on); put("ack", true); put("accepted", accept) }
    }

    /** Vom Handy gekommen (Server): Frage oder Antwort. */
    fun fromPhone(o: JSONObject) {
        val on = o.optBoolean("on")
        if (o.optBoolean("ack")) {
            note = if (o.optBoolean("accepted")) "Smartphone: Schnell-Sync ${if (on) "an" else "aus"} ✓" else "Smartphone hat Schnell-Sync nicht umgestellt – am Smartphone ist es ${if (on) "aus" else "an"}"
        } else if (on != Prefs.fastSync) ask = on
    }
}
