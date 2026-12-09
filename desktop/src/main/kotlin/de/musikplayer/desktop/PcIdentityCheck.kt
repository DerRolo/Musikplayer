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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Interpret gegenprüfen am PC – gleiche Prüfung wie am Smartphone (IdentityCheck): für jedes Lied bei MusicBrainz nach
 * Titel und Länge suchen und schauen, welcher Interpret dazu passt (Sicherheit 0–100).
 *  - gleicher Interpret → bestätigt; anderer → Vorschlag (Optionen › Klang & Suche › Interpret prüfen).
 *  - ist der bisherige Interpret unsicher und die Prüfung eindeutig, zeigt die App gleich den gefundenen.
 * Ergebnisse werden mit dem Smartphone geteilt („.musikplayer/<Gerät>.idcheck“): was eines geprüft hat, übernimmt das andere.
 * MusicBrainz erlaubt 1 Anfrage pro Sekunde je Internetanschluss – solange der PC prüft, wartet das Smartphone.
 */
object PcIdentityCheck {
    /** Ergebnis: gefundener Interpret/Titel, Sicherheit, geprüfter Stand (Interpret|Titel|Länge), vom anderen Gerät?, abgelehnt? */
    class R(val artist: String, val title: String, val score: Int, val key: String, val shared: Boolean = false, val rejected: Boolean = false)

    private val map = HashMap<String, R>()
    private val file = File(Prefs.dir, "identity.json")
    @Volatile private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    var done by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    var computedRun by mutableStateOf(0)
        private set
    var adoptedRun by mutableStateOf(0)
        private set
    var info by mutableStateOf<String?>(null)
        private set
    var tick by mutableStateOf(0)
        private set
    val running: Boolean get() = job?.isActive == true

    private fun k(rel: String) = rel.lowercase()
    private fun cleanTitle(s: String): String = s
        .replace(Regex("\\s*[\\(\\[](feat\\.?|ft\\.?|featuring|with)\\s[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s.*$", RegexOption.IGNORE_CASE), "")
        .trim()

    /** Interpret, wie er ohne Prüfung gilt (gemeinsam gesetzt oder aus der Datei) – Grundlage des Prüfschlüssels. */
    private fun baseArtist(t: PcTrack): String = PcShared.of(t.rel)?.artist?.ifBlank { null } ?: t.artist
    // „v2“: Prüfung mit allen Mitwirkenden und Ordner-Hinweis (alte Ergebnisse werden neu geprüft)
    fun keyOf(t: PcTrack): String = "v2|" + Identity.compact(baseArtist(t)) + "|" + Identity.compact(cleanTitle(t.title)) + "|" + (t.durationMs / 5000)

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            if (!file.isFile) return
            val o = JSONObject(file.readText())
            for (key in o.keys()) {
                val x = o.optJSONObject(key) ?: continue
                map[key] = R(x.optString("a"), x.optString("t"), x.optInt("s"), x.optString("k"), x.optBoolean("sh"), x.optBoolean("rj"))
            }
        } catch (e: Exception) { AppLog.e("Interpret", "identity.json nicht lesbar", e) }
    }

    @Synchronized
    private fun save() {
        try {
            val o = JSONObject()
            for ((key, r) in map) o.put(key, JSONObject().put("a", r.artist).put("t", r.title).put("s", r.score).put("k", r.key).put("sh", r.shared).put("rj", r.rejected))
            val tmp = File(file.path + ".tmp"); tmp.writeText(o.toString()); if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (e: Exception) { }
    }

    @Synchronized fun of(rel: String): R? { load(); return map[k(rel)] }

    /** Gilt das Ergebnis noch? Gleicher Schlüssel (auch von vor „v2“) oder derselbe Interpret schon bestätigt (Datei nur umbenannt). */
    fun isCurrent(t: PcTrack, r: R?): Boolean {
        if (r == null) return false
        val key = keyOf(t)
        if (r.key == key || r.key.removePrefix("v2|") == key.removePrefix("v2|")) return true
        return r.artist.isNotEmpty() && Identity.compact(r.artist) == Identity.compact(baseArtist(t))
    }
    @Synchronized private fun put(rel: String, r: R) { map[k(rel)] = r }

    /** Verschoben/umbenannt (PcMoves). */
    @Synchronized fun moved(from: String, to: String) { load(); map.remove(k(from))?.let { map[k(to)] = it } }

    /** Für die Anzeige: Lieder, die geprüft werden (länger als 30 s), und davon schon geprüft (aktueller Stand). */
    fun eligible(): List<PcTrack> = PcLibrary.tracks.filter { it.durationMs > 30_000 }
    fun checkedCount(): Int { load(); return eligible().count { isCurrent(it, of(it.rel)) } }

    /** Vorschläge: gefundener Interpret weicht ab (sicher genug), nicht abgelehnt und nicht schon so gesetzt. */
    fun suggestions(): List<Pair<PcTrack, R>> {
        load()
        return eligible().mapNotNull { t ->
            val r = of(t.rel) ?: return@mapNotNull null
            // ab 80 % wie am Smartphone – darunter ist es meist nur ein anderes Lied mit gleichem Titel
            if (r.rejected || r.artist.isBlank() || r.score < 80 || r.key != keyOf(t)) return@mapNotNull null
            if (Identity.compact(r.artist) == Identity.compact(baseArtist(t))) null else t to r
        }.sortedByDescending { it.second.score }
    }

    /** Abgelehnte Vorschläge (für „Erledigt“), mit „Wieder prüfen“. */
    fun rejectedList(): List<Pair<PcTrack, R>> { load(); return eligible().mapNotNull { t -> of(t.rel)?.takeIf { it.rejected }?.let { t to it } } }
    fun unreject(t: PcTrack) {
        synchronized(this) { map[k(t.rel)]?.let { r -> map[k(t.rel)] = R(r.artist, r.title, r.score, r.key, r.shared, false) } }
        save(); tick++
    }

    /** Vorschlag übernehmen: Interpret gemeinsam setzen (geht übers Sync auch ans Smartphone). */
    fun accept(list: List<Pair<PcTrack, R>>) {
        for ((t, r) in list) PhoneLink.edit("artist", listOf(t.id), r.artist)
        tick++
    }

    /** Vorschlag ablehnen: bleibt beim bisherigen Interpreten (bis sich Titel/Interpret/Länge ändern). */
    fun reject(list: List<Pair<PcTrack, R>>) {
        synchronized(this) { for ((t, r) in list) map[k(t.rel)] = R(r.artist, r.title, r.score, r.key, r.shared, true) }
        save(); tick++
    }

    /** Prüfung starten (Hintergrund; [PcTasks]-Pause gilt). [all] = auch schon Geprüfte nochmal. */
    fun start(all: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            delay(if (all) 0 else 20_000)
            load()
            if (all) synchronized(this@PcIdentityCheck) { map.entries.removeAll { !it.value.rejected } }
            syncShared()
            val todo = eligible().filter { !isCurrent(it, of(it.rel)) }
                .sortedBy { if (baseArtist(it).isBlank()) 0 else 1 }
            if (todo.isEmpty()) { tick++; return@launch }
            total = todo.size; done = 0; computedRun = 0; adoptedRun = 0
            AppLog.i("Interpret", "Gegenprüfung am PC: ${todo.size} Lieder")
            var fails = 0
            for ((i, t) in todo.withIndex()) {
                if (!isActive) break
                PcTasks.gate()
                // inzwischen vom Smartphone geprüft? dann übernehmen statt fragen
                if (i % 25 == 0) syncShared()
                if (isCurrent(t, of(t.rel))) { done++; continue }
                info = "Interpret prüfen … ${done + 1}/${todo.size}"
                val r = withContext(Dispatchers.IO) { try { check(t) } catch (e: Exception) { null } }
                if (r == null) { if (++fails >= 3) { info = "Pausiert – keine Verbindung zu MusicBrainz"; break }; delay(10_000); continue }
                fails = 0
                put(t.rel, r); done++; computedRun++
                if (done % 25 == 0) { save(); tick++ }
            }
            save(); syncShared(force = true); tick++
            if (info?.startsWith("Pausiert") != true) info = null
            AppLog.i("Interpret", "Gegenprüfung am PC fertig: $computedRun geprüft, $adoptedRun vom Smartphone übernommen")
        }
    }

    /** Beim Start: neue Lieder automatisch prüfen (wie am Smartphone Teil der Hintergrund-Analyse). */
    fun autoStart() { if (!running) start(false) }

    /** Gleiche Anfrage und Gewichtung wie am Smartphone. R mit leerem Interpreten = nichts Eindeutiges; null = Netzfehler. */
    private fun check(t: PcTrack): R? {
        val key = keyOf(t)
        val title = cleanTitle(t.title).ifBlank { return R("", "", 0, key) }
        val sec = t.durationMs / 1000
        val q = "recording:\"${PcGenres.esc(title)}\" AND dur:[${(sec - 4) * 1000} TO ${(sec + 4) * 1000}]"
        val js = PcGenres.get("https://musicbrainz.org/ws/2/recording?fmt=json&limit=15&query=" + URLEncoder.encode(q, "UTF-8")) ?: return null
        val arr = js.optJSONArray("recordings") ?: return R("", "", 0, key)
        val want = Identity.compact(title)
        val byArtist = HashMap<String, Double>(); val names = HashMap<String, String>(); val titles = HashMap<String, String>()
        val everyone = HashSet<String>()   // alle Mitwirkenden aller passenden Aufnahmen, auch „genannt als“ (Makaveli = 2Pac)
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val rt = r.optString("title")
            if (Identity.compact(cleanTitle(rt)) != want) continue
            val len = r.optLong("length", 0L) / 1000
            val durOk = if (len <= 0) 0.6 else if (kotlin.math.abs(len - sec) <= 3) 1.0 else 0.7
            val credits = r.optJSONArray("artist-credit") ?: continue
            for (j in 0 until credits.length()) credits.optJSONObject(j)?.let { cr ->
                Identity.compact(cr.optString("name")).takeIf { it.length >= 2 }?.let { everyone += it }
                Identity.compact(cr.optJSONObject("artist")?.optString("name").orEmpty()).takeIf { it.length >= 2 }?.let { everyone += it }
            }
            val first = credits.optJSONObject(0) ?: continue
            // eigentlicher Interpret (nicht der „genannt als“-Name), damit Aliasse zusammenfallen
            val a = first.optJSONObject("artist")?.optString("name").orEmpty().ifEmpty { first.optString("name") }
            if (a.isBlank()) continue
            val c = Identity.compact(a)
            byArtist.merge(c, r.optInt("score") / 100.0 * durOk, Double::plus)
            names.putIfAbsent(c, a); titles.putIfAbsent(c, rt)
        }
        if (byArtist.isEmpty()) return R("", "", 0, key)
        val sorted = byArtist.entries.sortedByDescending { it.value }
        val best = sorted[0]
        val second = sorted.getOrNull(1)?.value ?: 0.0
        val share = best.value / (best.value + second)
        var score = (100 * kotlin.math.min(1.0, best.value / 1.5) * share).toInt().coerceIn(0, 99)
        // bisheriger Interpret (oder einer von mehreren) wirkt bei einer passenden Aufnahme mit → bestätigt, Interpret bleibt
        val cur = baseArtist(t)
        val parts = (Names.artistParts(cur) + cur).map { Identity.compact(it) }.filter { it.length >= 2 }.distinct()
        if (parts.any { p -> everyone.any { it == p || (p.length >= 4 && it.length >= 4 && (it.contains(p) || p.contains(it))) } }) return R(cur, titles[best.key]!!, 99, key)
        // liegt im Ordner des bisherigen Interpreten („HipHop/2Pac/…“): das hast du so einsortiert – Gegenvorschlag deutlich schwächer
        val segs = t.rel.replace('\\', '/').split('/').dropLast(1).map { Identity.compact(it) }
        if (parts.any { p -> p in segs }) score -= 30
        return R(names[best.key]!!, titles[best.key]!!, score.coerceAtLeast(0), key)
    }

    // ---------- Austausch mit dem Smartphone: „.musikplayer/<Gerät>.idcheck“ ----------

    private val seen = HashMap<String, Pair<String, Long>>()
    /** Nach einem Sync: alles neu lesen und die eigene Datei gleich schreiben. */
    fun forget() = synchronized(syncLock) { seen.clear(); lastWrite = 0L }
    private var lastWrite = 0L
    private var lastHash = 0

    /** Fremde Ergebnisse übernehmen (wo hier keins ist), eigene schreiben (höchstens alle 2 Minuten, außer [force]). */
    private val syncLock = Any()
    fun syncShared(force: Boolean = false) = synchronized(syncLock) { syncSharedLocked(force) }
    private fun syncSharedLocked(force: Boolean) {
        val d = PcShared.dir() ?: return
        if (!d.isDirectory) return
        load()
        val byRel = PcLibrary.tracks.associateBy { k(it.rel) }
        var took = 0
        if (byRel.isEmpty()) return
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".idcheck") && x.name != Prefs.pcId + ".idcheck" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val sig = "${f.lastModified()}|${byRel.size}"
            val was = seen[f.name]
            if (was != null && was.first == sig && System.currentTimeMillis() - was.second < 600_000) continue
            try {
                val t = JSONObject(f.readText()).optJSONObject("t") ?: JSONObject()
                for (rel in t.keys()) {
                    val tr = byRel[k(rel)] ?: continue
                    val a = t.optJSONArray(rel) ?: continue
                    val key = keyOf(tr)
                    if (of(tr.rel)?.key == key) continue
                    put(tr.rel, R(a.optString(0), a.optString(1), a.optInt(2), key, shared = true)); took++
                }
                seen[f.name] = sig to System.currentTimeMillis()
            } catch (e: Exception) { }
        }
        if (took > 0) { adoptedRun += took; save(); tick++; AppLog.i("Interpret", "$took Prüfungen vom Smartphone übernommen") }
        val now = System.currentTimeMillis()
        if (!force && now - lastWrite < 120_000) return
        val o = JSONObject()
        var h = 0
        val keys = PcLibrary.tracks.map { it to keyOf(it) }   // außerhalb der Sperre (liest PcShared)
        synchronized(this) {
            for ((tr, key) in keys) {
                val r = map[k(tr.rel)] ?: continue
                if (r.shared || r.key != key) continue   // nur selbst Geprüftes und Aktuelles weitergeben
                val a = JSONArray().put(r.artist).put(r.title).put(r.score)
                o.put(tr.rel, a); h = h * 31 + tr.rel.hashCode() + a.toString().hashCode()
            }
        }
        if (h == lastHash) return
        try {
            val f = File(d, Prefs.pcId + ".idcheck"); val tmp = File(d, Prefs.pcId + ".idcheck.tmp")
            tmp.writeText(JSONObject().put("dev", Prefs.pcId).put("t", o).toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            lastHash = h; lastWrite = now
        } catch (e: Exception) { AppLog.e("Interpret", "Prüfungen teilen", e) }
    }
}
