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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Interpret gegenprüfen (Teil der Hintergrund-Analyse): Für jedes Lied bei MusicBrainz nach Titel und Länge suchen
 * und schauen, welcher Interpret dort dazu passt. Ergebnis je Lied mit Sicherheit (0–100):
 *  - gleicher Interpret → bestätigt (die Sicherheit in Aufräumen steigt);
 *  - anderer Interpret → Vorschlag; ist der bisherige Interpret unsicher (keiner, Kanal-Name) und die Prüfung eindeutig,
 *    zeigt die App gleich den gefundenen.
 * Unsichere Lieder zuerst, danach der Rest. Gemerkt wird je Lied mit „Interpret|Titel|Länge“ – ändert sich das
 * (umbenannt, anders zugeordnet), wird nur dieses Lied neu geprüft. MusicBrainz erlaubt 1 Anfrage pro Sekunde.
 */
object IdentityCheck {
    /** Ergebnis: gefundener Interpret und Titel, Sicherheit, und für welchen Stand (Interpret|Titel|Länge) geprüft wurde. */
    class R(val artist: String, val title: String, val score: Int, val key: String)

    // ohne Sperre lesbar: die Oberfläche fragt oft nach, das Schreiben der Datei darf sie nie aufhalten (sonst „App reagiert nicht“)
    private val map = java.util.concurrent.ConcurrentHashMap<String, R>()
    private var file: File? = null
    @Volatile private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var info by mutableStateOf<String?>(null)
        private set
    /** Nach neuen Ergebnissen: Bibliothek neu zusammenstellen (setzt die App). */
    var onChanged: (() -> Unit)? = null

    val running: Boolean get() = job?.isActive == true

    // „v2“: Prüfung mit allen Mitwirkenden und Ordner-Hinweis (alte Ergebnisse werden neu geprüft)
    fun keyOf(t: Track): String = "v2|" + Identity.compact(t.artist) + "|" + Identity.compact(MusicBrainzGenres.cleanTitle(t.title)) + "|" + (t.durationMs / 5000)

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.applicationContext.filesDir, "identity.json"); file = f
        try {
            if (!f.isFile) return
            val o = JSONObject(f.readText())
            for (k in o.keys()) { val x = o.optJSONObject(k) ?: continue; map[k] = R(x.optString("a"), x.optString("t"), x.optInt("s"), x.optString("k")) }
        } catch (e: Exception) { AppLog.w("Interpret", "identity.json nicht lesbar", e) }
    }

    fun of(path: String): R? = map[path]

    /** Prüfsumme über alle gespeicherten Ergebnisse (unabhängig von der Reihenfolge) – ändert sich, sobald ein Ergebnis dazukommt oder sich ändert. */
    fun contentHash(): Long {
        var h = 0L
        for ((k, r) in map.entries.toList()) h += ((k.hashCode().toLong() * 31 + r.artist.hashCode()) * 31 + r.score) * 31 + r.key.hashCode() + r.title.hashCode()
        return h * 31 + map.size
    }

    private fun put(path: String, r: R) { map[path] = r }

    /**
     * Gilt das gespeicherte Ergebnis noch? Gleicher Schlüssel – auch aus der Zeit vor „v2“ (sonst würden nach einem Update alle
     * 5.000 Lieder neu geprüft) – oder derselbe Interpret wurde schon bestätigt (Datei nur umbenannt, Titel bereinigt).
     */
    fun isCurrent(t: Track, r: R?): Boolean {
        if (r == null) return false
        val k = keyOf(t)
        if (r.key == k || r.key.removePrefix("v2|") == k.removePrefix("v2|")) return true
        return r.artist.isNotEmpty() && Identity.compact(r.artist) == Identity.compact(t.artist)
    }

    private val saveLock = Any()
    private fun save() {
        val f = file ?: return
        synchronized(saveLock) { try {
            val o = JSONObject()
            for ((k, r) in map.entries.toList()) o.put(k, JSONObject().put("a", r.artist).put("t", r.title).put("s", r.score).put("k", r.key))
            val tmp = File(f.path + ".tmp"); tmp.writeText(o.toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        } catch (e: Exception) { } }
    }

    /** Umbenannte/verschobene Dateien. */
    fun remap(m: Map<String, String>) { for ((a, b) in m) map.remove(a)?.let { map[b] = it } }

    /** Prüfung starten (läuft im Hintergrund, Teil von [Analysis]). */
    fun start(ctx: Context) {
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        load(app)
        job = scope.launch {
            delay(5_000)
            Library.ensureLoaded(app)
            // unsichere zuerst (kein Interpret, Kanal-Name, niedrige Sicherheit), dann alle anderen
            val todo = Library.allTracks.filter { t ->
                t.durationMs > 30_000 && !t.manual && !isCurrent(t, of(t.path))
            }.sortedBy { if (it.artist == UNKNOWN_ARTIST || it.idScore < Identity.SURE) 0 else 1 }
            try { syncShared(app) } catch (e: Exception) { }
            if (todo.isEmpty()) return@launch
            total = todo.size; done = 0
            AppLog.i("Interpret", "Gegenprüfung: ${todo.size} Lieder")
            var fails = 0; var changed = 0
            for ((i, t) in todo.withIndex()) {
                if (!isActive) break
                Analysis.gate()
                // inzwischen vom PC geprüft? dann übernehmen statt selbst fragen
                if (i % 25 == 0) try { syncShared(app) } catch (e: Exception) { }
                if (isCurrent(t, of(t.path))) { done++; continue }
                info = "Interpret prüfen … ${done + 1}/${todo.size}"
                val r = withContext(Dispatchers.IO) { try { check(t) } catch (e: Exception) { null } }
                if (r == null) { if (++fails >= 3) { info = "Pausiert – keine Verbindung zu MusicBrainz"; break }; delay(10_000); continue }
                fails = 0
                val before = of(t.path)
                put(t.path, r)
                done++
                // eine sichtbare Änderung: bald neu zusammenstellen (gebündelt)
                if (r.score >= Identity.SURE && Identity.compact(r.artist) != Identity.compact(t.artist) && before?.artist != r.artist) changed++
                if (done % 25 == 0) { save(); if (changed > 0) { changed = 0; onChanged?.invoke() } }
            }
            save()
            try { syncShared(app, force = true) } catch (e: Exception) { }
            if (changed > 0) onChanged?.invoke()
            info = null
            AppLog.i("Interpret", "Gegenprüfung fertig: $done geprüft")
        }
    }

    /** Für „Stand der Bibliothek“: Lieder, die geprüft werden (länger als 30 s, nicht von Hand gesetzt), und davon aktuell geprüft. */
    fun coverage(): Pair<Int, Int> {
        val el = Library.allTracks.filter { it.durationMs > 30_000 && !it.manual }
        return el.count { isCurrent(it, of(it.path)) } to el.size
    }

    // ---------- Austausch mit dem PC: „.musikplayer/<Gerät>.idcheck“ (gleiches Format wie am PC) ----------
    private val seen = HashMap<String, Pair<String, Long>>()
    /** Nach einem Sync: alles neu lesen und die eigene Datei gleich schreiben. */
    fun forget() = synchronized(syncLock) { seen.clear(); lastWrite = 0L }
    private var lastWrite = 0L
    private var lastHash = 0
    @Volatile var adopted = 0
        private set

    /** Fremde Ergebnisse übernehmen (wo hier keins ist), eigene schreiben (höchstens alle 2 Minuten, außer [force]). */
    private val syncLock = Any()
    fun syncShared(ctx: Context, force: Boolean = false) = synchronized(syncLock) { syncSharedLocked(ctx, force) }
    private fun syncSharedLocked(ctx: Context, force: Boolean) {
        load(ctx)
        val root = try { PlaylistFiles.root() } catch (e: Exception) { return }
        val d = File(root, ".musikplayer")
        if (!d.isDirectory) return
        fun rel(p: String): String? = if (p.startsWith(root.path + "/")) p.substring(root.path.length + 1) else null
        val byRel = HashMap<String, Track>()
        for (t in Library.allTracks) rel(t.path)?.let { byRel[it.lowercase()] = t }
        var took = 0
        if (byRel.isEmpty()) return
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".idcheck") && x.name != Store.deviceId + ".idcheck" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val sig = "${f.lastModified()}|${byRel.size}"
            val was = seen[f.name]
            if (was != null && was.first == sig && System.currentTimeMillis() - was.second < 600_000) continue
            try {
                val t = JSONObject(f.readText()).optJSONObject("t") ?: JSONObject()
                for (r in t.keys()) {
                    val tr = byRel[r.lowercase()] ?: continue
                    if (tr.manual || isCurrent(tr, of(tr.path))) continue
                    val a = t.optJSONArray(r) ?: continue
                    put(tr.path, R(a.optString(0), a.optString(1), a.optInt(2), keyOf(tr))); took++
                }
                seen[f.name] = sig to System.currentTimeMillis()
            } catch (e: Exception) { }
        }
        if (took > 0) { adopted += took; save(); AppLog.i("Interpret", "$took Prüfungen vom PC übernommen"); onChanged?.invoke() }
        val now = System.currentTimeMillis()
        if (!force && now - lastWrite < 120_000) return
        val o = JSONObject()
        var h = 0
        for (t in Library.allTracks) {
            val r = of(t.path) ?: continue
            if (r.key != keyOf(t)) continue
            val rp = rel(t.path) ?: continue
            val a = org.json.JSONArray().put(r.artist).put(r.title).put(r.score)
            o.put(rp, a); h = h * 31 + rp.hashCode() + a.toString().hashCode()
        }
        if (h == lastHash) return
        try {
            val f = File(d, Store.deviceId + ".idcheck"); val tmp = File(d, Store.deviceId + ".idcheck.tmp")
            tmp.writeText(JSONObject().put("dev", Store.deviceId).put("t", o).toString()); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            lastHash = h; lastWrite = now
        } catch (e: Exception) { AppLog.e("Interpret", "Prüfungen teilen", e) }
    }

    /**
     * Eine Anfrage: Aufnahmen mit diesem Titel und ähnlicher Länge. Je Interpret werden die Treffer gewichtet
     * (MusicBrainz-Wertung × Titel gleich × Länge passt), mehrere Veröffentlichungen desselben Interpreten bestätigen.
     * R mit leerem Interpreten = nichts Eindeutiges gefunden; null = Netzfehler.
     */
    private fun check(t: Track): R? {
        val title = MusicBrainzGenres.cleanTitle(t.title).ifBlank { return R("", "", 0, keyOf(t)) }
        val sec = t.durationMs / 1000
        val q = "recording:\"${MusicBrainzGenres.esc(title)}\" AND dur:[${(sec - 4) * 1000} TO ${(sec + 4) * 1000}]"
        val js = MusicBrainzGenres.get("https://musicbrainz.org/ws/2/recording?fmt=json&limit=15&query=" + URLEncoder.encode(q, "UTF-8")) ?: return null
        val arr = js.optJSONArray("recordings") ?: return R("", "", 0, keyOf(t))
        val want = Identity.compact(title)
        val byArtist = HashMap<String, Double>(); val names = HashMap<String, String>(); val titles = HashMap<String, String>()
        val everyone = HashSet<String>()   // alle Mitwirkenden aller passenden Aufnahmen, auch „genannt als“ (Makaveli = 2Pac)
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val rt = r.optString("title")
            if (Identity.compact(MusicBrainzGenres.cleanTitle(rt)) != want) continue
            val len = r.optLong("length", 0L) / 1000
            val durOk = if (len <= 0) 0.6 else if (kotlin.math.abs(len - sec) <= 3) 1.0 else 0.7
            val credits = r.optJSONArray("artist-credit") ?: continue
            for (j in 0 until credits.length()) credits.optJSONObject(j)?.let { cr ->
                Identity.compact(cr.optString("name")).takeIf { it.length >= 2 }?.let { everyone += it }
                Identity.compact(cr.optJSONObject("artist")?.optString("name").orEmpty()).takeIf { it.length >= 2 }?.let { everyone += it }
            }
            // Hauptinterpret = erster Name der Angabe (der eigentliche Interpret, nicht der „genannt als“-Name)
            val first = credits.optJSONObject(0) ?: continue
            val a = first.optJSONObject("artist")?.optString("name").orEmpty().ifEmpty { first.optString("name") }
            if (a.isBlank()) continue
            val c = Identity.compact(a)
            byArtist.merge(c, r.optInt("score") / 100.0 * durOk, Double::plus)
            names.putIfAbsent(c, a); titles.putIfAbsent(c, rt)
        }
        if (byArtist.isEmpty()) return R("", "", 0, keyOf(t))
        val sorted = byArtist.entries.sortedByDescending { it.value }
        val best = sorted[0]
        val second = sorted.getOrNull(1)?.value ?: 0.0
        // eindeutig, wenn deutlich vor dem nächsten; mehrere Treffer bestätigen
        val share = best.value / (best.value + second)
        var score = (100 * kotlin.math.min(1.0, best.value / 1.5) * share).toInt().coerceIn(0, 99)
        // bisheriger Interpret (oder einer von mehreren) wirkt bei einer passenden Aufnahme mit → bestätigt, Interpret bleibt
        val parts = (Names.artistParts(t.artist) + t.artist).map { Identity.compact(it) }.filter { it.length >= 2 }.distinct()
        if (parts.any { p -> everyone.any { it == p || (p.length >= 4 && it.length >= 4 && (it.contains(p) || p.contains(it))) } }) return R(t.artist, titles[best.key]!!, 99, keyOf(t))
        // liegt im Ordner des bisherigen Interpreten („HipHop/2Pac/…“): so einsortiert – Gegenvorschlag deutlich schwächer
        val segs = t.path.split('/').dropLast(1).map { Identity.compact(it) }
        if (parts.any { p -> p in segs }) score -= 30
        return R(names[best.key]!!, titles[best.key]!!, score.coerceAtLeast(0), keyOf(t))
    }
}
