package de.musikplayer.app

import android.content.Context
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
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Abgleich mit dem Musikordner am PC („Meine Geräte“) – in beide Richtungen, gelöscht wird nie.
 * Das Handy holt neue Lieder vom PC nach Music/<Interpret>/<Album>/ (wie beim Übernehmen im Jam, mit Duplikat-Erkennung);
 * der PC holt sich neue Lieder vom Handy selbst. Starten kann man auf beiden Seiten.
 */
object DeviceSync {
    /** PC-Server-Port (derselbe wie beim Koppeln). */
    const val PC_PORT = Devices.PC_PORT

    data class Progress(val total: Int, val done: Int, val failed: Int, val current: String, val finished: Boolean) {
        fun toJson(): JSONObject = JSONObject().put("total", total).put("done", done).put("failed", failed).put("current", current).put("finished", finished)
    }

    /**
     * Prüfergebnis (siehe [SyncMatch]): neu fürs Handy, neu für den PC, schon auf beiden (nach Stufe), „vielleicht schon da“
     * (nachfragen) und „bessere Angaben auf der anderen Seite“. [pcTracks]/[phoneTracks] zum Ausführen.
     */
    data class Plan(
        val device: PairedDevice, val base: String, val result: SyncMatch.Result,
        val pcTracks: Map<Long, RemoteTrack>, val phoneTracks: Map<Long, Track>
    )

    /**
     * Was beim Ausführen gewählt ist – je Liste die Positionen im Ergebnis. [ignore] = Schlüssel, die nicht mehr
     * vorgeschlagen werden sollen.
     */
    data class Choice(val toPhone: Set<Int>, val toPc: Set<Int>, val maybe: Set<Int>, val better: Set<Int>, val ignore: Set<String> = emptySet())

    /** Zuletzt vom PC angefragter Plan (der PC zeigt ihn an und schickt dann seine Wahl). */
    @Volatile private var remotePlan: Plan? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Vom PC aufs Handy (hier). */
    var progress by mutableStateOf<Progress?>(null)
        private set

    /** Manuell abgebrochen: das laufende Lied wird noch fertig, der Rest bleibt für das nächste Mal. */
    @Volatile var cancelled = false

    /** Knopf „Abbrechen“: auch dem PC Bescheid geben, der gerade vom Smartphone holt. */
    fun stop(dev: PairedDevice?, base: String?) {
        cancelled = true
        if (dev != null && base != null) scope.launch(Dispatchers.IO) { try { http("$base/pc/sync/stop", dev, "{}") } catch (e: Exception) { } }
    }

    private var peer: Pair<PairedDevice, String>? = null
    fun stop() = stop(peer?.first, peer?.second)

    /** Vom Handy auf den PC (vom PC gemeldet). */
    var pcProgress by mutableStateOf<Progress?>(null)
        private set
    var plan by mutableStateOf<Plan?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun http(url: String, dev: PairedDevice, post: String? = null, timeout: Int = 8000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout + 7000
        c.setRequestProperty("X-Dev", Store.deviceId); c.setRequestProperty("X-Key", dev.key)
        c.setRequestProperty("X-Ver", Devices.myVersionCached); c.setRequestProperty("X-Proto", Devices.PROTO.toString())
        try {
            if (post != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(post.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            if (code !in 200..299) throw RuntimeException(
                try { JSONObject(text).optString("error").ifBlank { "Fehler $code" } } catch (e: Exception) { "Fehler $code" }
            )
            return text
        } finally { c.disconnect() }
    }

    private fun parseTracks(a: JSONArray?): List<RemoteTrack> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { try { RemoteTrack.from(a.getJSONObject(it)) } catch (e: Exception) { null } }

    /** Welche der Lieder fehlen auf dem Handy? (gleiche Regeln wie die Duplikat-Suche) */
    fun missingHere(ctx: Context, list: List<RemoteTrack>): List<RemoteTrack> {
        Library.ensureLoaded(ctx)
        val m = Dupes.Matcher(Library.allTracks)
        return list.filter { m.find(it.asProbe()) == null }
    }

    // ---------- Vergleichen ----------

    /** Die Lieder des Handys mit Klang-ID und früheren Namen (auch gesperrte – die sollen nicht neu kommen). */
    private fun phoneSides(ctx: Context): Pair<List<SyncMatch.Side>, Map<Long, Track>> {
        Library.ensureLoaded(ctx)
        SoundPrints.load(ctx)
        val all = Library.allTracks.toList()
        val sides = all.map { t ->
            val e = SoundPrints.of(t)
            SyncMatch.Side(
                t.id, t.title, if (t.artist == UNKNOWN_ARTIST) "" else t.artist, t.albumName, Genres.of(t).joinToString(" · "),
                t.durationMs, t.fileName, t.size, Store.oldNames[t.path].orEmpty(), e?.key, e?.fp, Library.musicDir(ctx, t.path)
            )
        }
        return sides to all.associateBy { it.id }
    }

    /** Liste und Klang-IDs des PCs holen. */
    private fun pcSides(base: String, dev: PairedDevice): Triple<List<SyncMatch.Side>, Map<Long, RemoteTrack>, Boolean> {
        val pc = JSONObject(http("$base/pc/library", dev, timeout = 15000))
        if (pc.optString("dir").isBlank()) throw RuntimeException("Am PC ist noch kein Musikordner gewählt (PC-App → Abgleich)")
        val tracks = parseTracks(pc.optJSONArray("tracks"))
        val prints = HashMap<Long, Pair<String?, IntArray>>()
        var havePrints = false
        try {
            val c = URL("$base/pc/fp").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 60000
            c.setRequestProperty("X-Dev", Store.deviceId); c.setRequestProperty("X-Key", dev.key)
            c.setRequestProperty("X-Ver", Devices.myVersionCached); c.setRequestProperty("X-Proto", Devices.PROTO.toString())
            try {
                if (c.responseCode == 200) java.io.DataInputStream(c.inputStream.buffered(1 shl 16)).use { inp ->
                    if (inp.readInt() == SoundId.VERSION) {
                        havePrints = true
                        repeat(inp.readInt()) {
                            val id = inp.readLong(); val key = inp.readUTF().ifEmpty { null }
                            val fp = IntArray(inp.readInt()) { inp.readInt() }
                            prints[id] = key to fp
                        }
                    }
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { }
        val sides = tracks.map { r ->
            val pr = prints[r.id]
            SyncMatch.Side(
                r.id, r.title, if (r.artist == UNKNOWN_ARTIST) "" else r.artist, r.albumName, "",
                r.durationMs, r.fileName, r.size, emptyList(), pr?.first, pr?.second, r.dir
            )
        }
        return Triple(sides, tracks.associateBy { it.id }, havePrints)
    }

    /** Plan erstellen (läuft im Hintergrund-Thread). */
    fun buildPlan(ctx: Context, dev: PairedDevice, base: String): Plan {
        val app = ctx.applicationContext
        val t0 = System.currentTimeMillis()
        val (phone, phoneById) = phoneSides(app)
        val t1 = System.currentTimeMillis()
        val (pc, pcById, pcPrints) = pcSides(base, dev)
        val t2 = System.currentTimeMillis()
        val phoneReady = phone.count { (it.fp?.size ?: 0) > 0 }
        val pcReady = pc.count { (it.fp?.size ?: 0) > 0 }
        val note = if (phoneReady < phone.size || pcReady < pc.size)
            "Klang-IDs: Smartphone $phoneReady/${phone.size}, PC " + (if (pcPrints) "$pcReady/${pc.size}" else "– (PC-App aktualisieren)") +
                ". Ohne Klang-ID wird nach Name und Länge verglichen."
        else null
        // „nicht mehr vorschlagen“ herausnehmen (Anzahl steht im Plan)
        var r = SyncMatch.compare(phone, pc, note).without(Store.syncIgnore)
        // Gesperrte Lieder (auch nur aus der Mediathek gesperrte) nie auf den PC schicken
        r = r.copy(toPc = r.toPc.filter { s -> phoneById[s.id]?.let { !Store.isBlocked(it) && !Store.isSoftBlocked(it) } ?: false })
        val t3 = System.currentTimeMillis()
        AppLog.i("Abgleich", "Prüfen: Handy ${t1 - t0} ms (${phone.size} Lieder), PC ${t2 - t1} ms (${pc.size} Lieder), Vergleich ${t3 - t2} ms")
        Analysis.kick(app)
        return Plan(dev, base, r, pcById, phoneById)
    }

    // ---------- Vom Handy aus starten ----------

    /** Syncthing verbinden: Der PC richtet beide Seiten ein (er kennt seine Syncthing-Daten). Blockiert, Text fürs Anzeigen. */
    fun askPcSyncthing(dev: PairedDevice): String {
        val addr = Devices.addressOf(dev.id) ?: return "PC nicht erreichbar – ist die PC-App offen?"
        return try {
            val o = JSONObject(http("http://$addr:$PC_PORT/pc/st/setup", dev, post = "{}", timeout = 60000))
            o.optString("msg").ifEmpty { if (o.optBoolean("ok")) "Verbunden ✓" else "Hat nicht geklappt" }
        } catch (e: Exception) { e.message ?: "Hat nicht geklappt" }
    }

    /** Prüfen, was wo fehlt. Der PC muss dafür offen sein (er meldet sich dann regelmäßig, so kennt das Handy seine Adresse). */
    fun check(ctx: Context, dev: PairedDevice) {
        val addr = Devices.addressOf(dev.id) ?: run { error = "PC nicht erreichbar – ist die PC-App offen?"; return }
        Devices.mismatch(ctx, dev.id)?.let { (me, pc) -> error = "Versionen unterschiedlich (Smartphone $me, PC ${pc.ifEmpty { "alt" }}) – bitte erst aktualisieren"; return }
        val base = "http://$addr:$PC_PORT"
        val app = ctx.applicationContext
        checking = true; error = null; plan = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try { buildPlan(app, dev, base) to null } catch (e: Exception) { null to (e.message ?: "Fehler beim Prüfen") }
            }
            checking = false
            plan = res.first
            error = res.second
        }
    }

    fun clearPlan() { plan = null }

    /** Abgleich ausführen. */
    fun run(ctx: Context, p: Plan, c: Choice) {
        plan = null; error = null
        cancelled = false; peer = p.device to p.base
        val app = ctx.applicationContext
        val r = p.result
        val pickedMaybe = r.maybe.filterIndexed { i, _ -> i in c.maybe }
        Store.addSyncIgnore(app, c.ignore)
        val pullIds = r.toPhone.filterIndexed { i, _ -> i in c.toPhone }.map { it.id } + pickedMaybe.filter { it.toPhone }.map { it.src.id }
        val pcIds = r.toPc.filterIndexed { i, _ -> i in c.toPc }.map { it.id } + pickedMaybe.filter { !it.toPhone }.map { it.src.id }
        val picked = r.better.filterIndexed { i, _ -> i in c.better }
        scope.launch {
            val n = withContext(Dispatchers.IO) { applyBetter(app, p, picked.filter { it.onPhone }) }
            val ren = picked.filter { !it.onPhone }
            if (ren.isNotEmpty()) withContext(Dispatchers.IO) {
                try {
                    val items = JSONArray(ren.map { JSONObject().put("id", it.pc.id).put("name", it.phone.title) })
                    http("${p.base}/pc/sync/rename", p.device, JSONObject().put("items", items).toString())
                } catch (e: Exception) { error = "PC-Dateien umbenennen: " + (e.message ?: "Fehler") }
            }
            if (n > 0) Devices.onMessage?.invoke("Bessere Angaben bei $n Liedern übernommen")
        }
        if (pullIds.isNotEmpty()) scope.launch { pull(app, p.base, p.device, pullIds.mapNotNull { p.pcTracks[it] }) }
        if (pcIds.isNotEmpty()) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try { http("${p.base}/pc/sync/pull", p.device, JSONObject().put("ids", JSONArray(pcIds)).toString()); true }
                catch (e: Exception) { error = e.message; false }
            }
            if (ok) watchPc(p.base, p.device)
        }
    }

    /** Bessere Angaben vom PC auf dem Handy übernehmen: Interpret, Album, Titel (= Dateiname; „Name schon vergeben“ bleibt). */
    private fun applyBetter(ctx: Context, p: Plan, list: List<SyncMatch.Better>): Int {
        var n = 0
        val renames = ArrayList<Pair<Track, String>>()
        for (b in list) {
            val t = p.phoneTracks[b.phone.id] ?: continue
            var changed = false
            if (b.pc.artist.isNotBlank() && b.pc.artist != t.artist) { Store.setTrackArtist(ctx, t.path, b.pc.artist); changed = true }
            if (b.pc.album.isNotBlank() && t.albumName.isBlank()) { Store.setAlbum(ctx, listOf(t.path), b.pc.album); changed = true }
            val want = Names.fileBaseName(b.pc.title)
            if (want.isNotBlank() && want != t.fileName.substringBeforeLast('.')) { renames += t to want; changed = true }
            if (changed) n++
        }
        if (renames.isNotEmpty()) Library.renameFiles(ctx, renames)
        Library.load(ctx, verify = renames.isNotEmpty())   // nur wenn Dateien umbenannt wurden, alles prüfen
        Jam.onLibraryChanged?.invoke()
        return n
    }

    private suspend fun watchPc(base: String, dev: PairedDevice) {
        while (true) {
            delay(1200)
            val pr = withContext(Dispatchers.IO) {
                try { JSONObject(http("$base/pc/sync/state", dev, timeout = 4000)).optJSONObject("toPc") } catch (e: Exception) { null }
            }?.let { Progress(it.optInt("total"), it.optInt("done"), it.optInt("failed"), it.optString("current"), it.optBoolean("finished")) }
            if (pr != null) pcProgress = pr
            if (pr?.finished == true) break
        }
    }

    // ---------- Vom PC aus gestartet (über Devices: /c/sync/…) ----------

    /** Der PC fragt nach dem vollständigen Plan (vier Stufen); er zeigt ihn an und schickt dann seine Wahl ([runFromPc]). */
    fun planForPc(ctx: Context, dev: PairedDevice, base: String): JSONObject {
        val p = buildPlan(ctx, dev, base)
        remotePlan = p
        return p.result.toJson()
    }

    /** Wahl vom PC: [toPhone] = PC-Lieder, die das Handy holen soll; [better] = Handy-Ids, bei denen PC-Angaben übernommen werden. */
    fun runFromPc(ctx: Context, toPhone: List<Long>, better: List<Long>, ignore: List<String> = emptyList(), order: JSONArray? = null) {
        Store.addSyncIgnore(ctx.applicationContext, ignore)
        val p = remotePlan ?: return
        cancelled = false; peer = p.device to p.base
        val app = ctx.applicationContext
        scope.launch {
            // „Ordnung“: so ablegen/benennen wie am PC (der PC hat gewählt: „PC-Ordnung gilt“ für diese Lieder)
            if (order != null && order.length() > 0) {
                val moves = (0 until order.length()).mapNotNull { i ->
                    val o = order.optJSONObject(i) ?: return@mapNotNull null
                    val t = p.phoneTracks[o.optLong("id")] ?: return@mapNotNull null
                    Library.OrderMove(t, o.optString("dir"), o.optString("f").substringBeforeLast('.'), o.optString("a"), o.optString("al"), o.optString("t"))
                }
                val r = withContext(Dispatchers.IO) { val x = Library.applyOrder(app, moves); Library.load(app); x }
                Jam.onLibraryChanged?.invoke()
                Devices.onMessage?.invoke("Ordnung angewendet: ${r.done} Lieder" + (if (r.taken > 0) ", ${r.taken} Name schon vergeben" else "") + (if (r.failed > 0) ", ${r.failed} fehlgeschlagen" else ""))
            }
            val pick = p.result.better.filter { it.onPhone && it.phone.id in better.toHashSet() }
            if (pick.isNotEmpty()) {
                val n = withContext(Dispatchers.IO) { applyBetter(app, p, pick) }
                if (n > 0) Devices.onMessage?.invoke("Bessere Angaben bei $n Liedern übernommen")
            }
            val list = toPhone.mapNotNull { p.pcTracks[it] }
            if (list.isNotEmpty()) pull(app, p.base, p.device, list)
        }
    }

    /** Der PC fragt: welche dieser Lieder fehlen dir? */
    fun checkFromPc(ctx: Context, body: JSONObject): JSONObject {
        val list = parseTracks(body.optJSONArray("tracks"))
        return JSONObject().put("missing", JSONArray(missingHere(ctx, list).map { it.id }))
    }

    /** Der PC sagt: hol dir diese Lieder von mir. [base] = „http://<PC>:<Port>“. */
    fun pullFromPc(ctx: Context, dev: PairedDevice, base: String, ids: List<Long>) {
        cancelled = false; peer = dev to base
        val app = ctx.applicationContext
        scope.launch {
            val all = withContext(Dispatchers.IO) {
                try { parseTracks(JSONObject(http("$base/pc/library", dev, timeout = 15000)).optJSONArray("tracks")) } catch (e: Exception) { emptyList() }
            }
            val want = ids.toHashSet()
            pull(app, base, dev, all.filter { it.id in want })
        }
    }

    // ---------- Laden und einsortieren ----------

    private suspend fun pull(ctx: Context, base: String, dev: PairedDevice, tracks: List<RemoteTrack>) {
        val total = tracks.size
        if (total == 0) { progress = Progress(0, 0, 0, "", true); return }
        val fresh = ArrayList<Pair<String, RemoteTrack>>()
        var failed = 0
        for ((n, rt) in tracks.withIndex()) {
            // „Stoppen“: das laufende Lied ist fertig – Rest beim nächsten Mal, Angekommenes wird unten einsortiert
            if (cancelled || SyncActivity.stopRequested) { AppLog.i("Sync", "Gestoppt nach $n von $total"); break }
            progress = Progress(total, n - failed, failed, rt.title, false)
            val url = "$base/pc/file/${rt.id}?d=${q(Store.deviceId)}&k=${q(dev.key)}&v=${q(Devices.myVersionCached)}"
            val f = withContext(Dispatchers.IO) { Jam.downloadTo(url, rt) }
            if (f != null) fresh += f.path to rt else failed++
        }
        if (fresh.isNotEmpty()) withContext(Dispatchers.IO) {
            progress = Progress(total, fresh.size, failed, "Einsortieren …", false)
            Library.rescan(ctx, fresh.map { it.first })
            Library.load(ctx)
            for ((path, rt) in fresh) {
                val t = Library.allTracks.firstOrNull { it.path == path }
                if (rt.artist != UNKNOWN_ARTIST && rt.artist.isNotBlank() && t?.artist != rt.artist) Store.setTrackArtist(ctx, path, rt.artist)
                if (rt.albumName.isNotBlank() && t?.albumName != rt.albumName) Store.setAlbum(ctx, listOf(path), rt.albumName)
            }
            Library.load(ctx)
        }
        progress = Progress(total, fresh.size, failed, "", true)
        Jam.onLibraryChanged?.invoke()
        Devices.onMessage?.invoke("${fresh.size} Lieder vom PC geholt" + (if (failed > 0) ", $failed fehlgeschlagen" else ""))
    }
}
