package de.musikplayer.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Gemeinsame Schnitte und Lautstärke je Lied – Gegenstück zu AdjShared am PC (gleiches Dateiformat „<Ordner>/.musikplayer/<Geräte-Id>.cut“).
 * Je Lied: eigener Start/Ende (ms, −1 = automatisch), eigene Lautstärke (dB), „nie kürzen“, „nie angleichen“. Neueres gewinnt;
 * haben beide Geräte dasselbe Lied seit dem letzten Abgleich verschieden geändert, steht es als Konflikt zur Entscheidung da
 * (bis dahin gilt die eigene Änderung). Dazu: Messwerte der Lautheit (nur hier), Schalter „Gesperrte ignorieren“, „Lautstärke angleichen“.
 */
object AdjustShared {
    /**
     * [okS]/[okG] = Vorschlag für Stille bzw. Lautstärke geprüft und übernommen („passt so“) – auch wenn nichts zu schneiden ist.
     * So taucht er nicht wieder als offen auf. Abgelehnt = [offTrim]/[offNorm].
     */
    class Rec(val s: Long, val e: Long, val g: Double?, val offTrim: Boolean, val offNorm: Boolean, val t: Long, val okS: Boolean = false, val okG: Boolean = false) {
        /**
         * Gleich genug, um keinen Konflikt zu melden: Nur echte Unterschiede zählen (Schalter „nie kürzen/angleichen“, deutlich andere Schnittstellen).
         * Gemessene Lautstärke-Werte weichen zwischen den Geräten leicht ab und ein fehlender Wert heißt „automatisch“ – beides ist kein Widerspruch.
         */
        fun sameAs(o: Rec): Boolean {
            fun near(a: Long, b: Long) = a == b || (a >= 0 && b >= 0 && Math.abs(a - b) <= 750L)
            val gOk = g == null || o.g == null || Math.abs(g - o.g) <= 1.5
            return offTrim == o.offTrim && offNorm == o.offNorm && near(s, o.s) && near(e, o.e) && gOk
        }
        fun copy(s: Long = this.s, e: Long = this.e, g: Double? = this.g, offTrim: Boolean = this.offTrim, offNorm: Boolean = this.offNorm, t: Long = System.currentTimeMillis(),
                 okS: Boolean = this.okS, okG: Boolean = this.okG) =
            Rec(s, e, g, offTrim, offNorm, t, okS, okG)
        val empty: Boolean get() = s < 0 && e < 0 && g == null && !offTrim && !offNorm && !okS && !okG
        fun toJson(): JSONObject = JSONObject().put("s", s).put("e", e).put("g", g ?: JSONObject.NULL).put("ot", offTrim).put("on", offNorm).put("t", t)
            .put("ks", okS).put("kg", okG)
        fun describe(): String = buildString {
            if (s >= 0) append("Anfang ab ${secs(s)}")
            if (e >= 0) { if (isNotEmpty()) append(" · "); append("Ende bei ${secs(e)}") }
            if (g != null) { if (isNotEmpty()) append(" · "); append("%+.1f dB".format(java.util.Locale.GERMANY, g)) }
            if (offTrim) { if (isNotEmpty()) append(" · "); append("nie kürzen") }
            if (offNorm) { if (isNotEmpty()) append(" · "); append("nie angleichen") }
            if (isEmpty()) append("automatisch")
        }
        companion object {
            val NONE = Rec(-1, -1, null, false, false, 0L)
            fun from(x: JSONObject) = Rec(x.optLong("s", -1), x.optLong("e", -1), if (!x.has("g") || x.isNull("g")) null else x.optDouble("g"), x.optBoolean("ot"), x.optBoolean("on"), x.optLong("t"),
                x.optBoolean("ks"), x.optBoolean("kg"))
        }
    }
    class Conflict(val key: String, val mine: Rec, val theirs: Rec)

    /** Gemeinsame Schalter (gelten auf Handy und PC gleich), gleiches Format wie am PC. */
    class Cfg(val skip: Boolean, val norm: Boolean, val ign: Boolean, val accept: Boolean, val t: Long) {
        fun same(o: Cfg) = skip == o.skip && norm == o.norm && ign == o.ign && accept == o.accept
        fun toJson(): JSONObject = JSONObject().put("skip", skip).put("norm", norm).put("ign", ign).put("acc", accept).put("t", t)
        fun diffTo(o: Cfg): List<String> = buildList {
            fun w(b: Boolean) = if (b) "an" else "aus"
            if (skip != o.skip) add("Stille überspringen: ${w(skip)} → ${w(o.skip)}")
            if (norm != o.norm) add("Lautstärke angleichen: ${w(norm)} → ${w(o.norm)}")
            if (ign != o.ign) add("Gesperrte ignorieren: ${w(ign)} → ${w(o.ign)}")
            if (accept != o.accept) add("Einstellungen automatisch übernehmen: ${w(accept)} → ${w(o.accept)}")
        }
        companion object { fun from(x: JSONObject) = Cfg(x.optBoolean("skip", true), x.optBoolean("norm"), x.optBoolean("ign", true), x.optBoolean("acc"), x.optLong("t")) }
    }

    /** „Einstellungen anderer Geräte automatisch übernehmen“ (wird selbst auch abgeglichen). */
    var accept by mutableStateOf(false)
    /** Änderung eines anderen Geräts, die noch auf Entscheidung wartet. */
    var pending by mutableStateOf<Cfg?>(null)
        private set
    private var ownCfg: Cfg? = null
    private var baseCfg = 0L

    private fun current(t: Long) = Cfg(Store.skipSilence, autoNormalize, ignoreBlocked, accept, t)

    /** Nach jeder Änderung eines der gemeinsamen Schalter aufrufen (Zeitstempel, wird verteilt). */
    @Synchronized fun cfgChanged(ctx: Context) { ownCfg = current(System.currentTimeMillis()); pending = null; saveState(ctx); writeMine(ctx); tick++ }

    @Synchronized fun takeCfg(ctx: Context) {
        val c = pending ?: return
        Store.setSkipSilence(ctx, c.skip); autoNormalize = c.norm; ignoreBlocked = c.ign; accept = c.accept
        ownCfg = Cfg(c.skip, c.norm, c.ign, c.accept, c.t); baseCfg = c.t; pending = null
        saveState(ctx); writeMine(ctx); tick++
    }

    @Synchronized fun keepCfg(ctx: Context) {
        val c = pending ?: return
        baseCfg = c.t; ownCfg = current(System.currentTimeMillis()); pending = null
        saveState(ctx); writeMine(ctx); tick++
    }

    private fun secs(ms: Long) = "%.1f s".format(java.util.Locale.GERMANY, ms / 1000.0)

    var tick by mutableIntStateOf(0)
        private set
    var conflicts by mutableStateOf<List<Conflict>>(emptyList())
        private set

    // ---- Einstellungen (nur dieses Gerät) ----
    var ignoreBlocked by mutableStateOf(true)
    var autoNormalize by mutableStateOf(false)
    /** Neue Lieder automatisch im Hintergrund messen. */
    var autoRun by mutableStateOf(false)
    var target by mutableStateOf(-14.0)
    /** Vorhören in „Stille & Lautstärke“: 0 aus, 1 nachher (angepasst), 2 vorher (Original). */
    @Volatile var previewMode = 0

    private val own = HashMap<String, Rec>()
    private val base = HashMap<String, Long>()
    private val loud = HashMap<String, DoubleArray>()      // Pfad → [Größe, Änderungszeit, LUFS, Spitze]
    private var loaded = false
    private var lastText = ""

    private fun stateFile(ctx: Context) = File(ctx.filesDir, "adjust_state.json")
    private fun loudFile(ctx: Context) = File(ctx.filesDir, "adjust_loud.json")

    @Synchronized
    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val o = JSONObject(stateFile(ctx).readText())
            ignoreBlocked = o.optBoolean("ign", true); autoNormalize = o.optBoolean("norm", false); autoRun = o.optBoolean("auto", false); target = o.optDouble("target", -14.0)
            o.optJSONObject("own")?.let { tr -> for (k in tr.keys()) own[k] = Rec.from(tr.getJSONObject(k)) }
            o.optJSONObject("base")?.let { b -> for (k in b.keys()) base[k] = b.optLong(k) }
            o.optJSONObject("cfg")?.let { ownCfg = Cfg.from(it) }
            baseCfg = o.optLong("baseCfg"); accept = o.optBoolean("acc", ownCfg?.accept ?: false)
        } catch (e: Exception) { }
        try {
            val o = JSONObject(loudFile(ctx).readText())
            for (k in o.keys()) o.optJSONArray(k)?.let { a -> if (a.length() >= 4) loud[k] = doubleArrayOf(a.optDouble(0), a.optDouble(1), a.optDouble(2), a.optDouble(3)) }
        } catch (e: Exception) { }
    }

    fun init(ctx: Context) = load(ctx.applicationContext)
    private fun ensure() { if (!loaded) Library.appContext?.let { load(it) } }

    @Synchronized
    private fun saveState(ctx: Context) {
        try {
            val tr = JSONObject(); for ((k, v) in own) tr.put(k, v.toJson())
            val b = JSONObject(); for ((k, v) in base) b.put(k, v)
            stateFile(ctx).writeText(JSONObject().put("ign", ignoreBlocked).put("norm", autoNormalize).put("auto", autoRun).put("target", target).put("own", tr).put("base", b)
                .put("acc", accept).put("baseCfg", baseCfg).also { j -> ownCfg?.let { j.put("cfg", it.toJson()) } }.toString())
        } catch (e: Exception) { }
    }

    fun saveSettings(ctx: Context) { saveState(ctx); tick++ }

    /**
     * Dateien umbenannt/verschoben (alter → neuer Pfad): Entscheidungen und Messwerte mitnehmen.
     * Vorher gingen sie dabei verloren – übernommene oder abgelehnte Vorschläge tauchten dann wieder als offen auf.
     */
    fun remap(ctx: Context, map: Map<String, String>) {
        if (map.isEmpty()) return
        load(ctx.applicationContext)
        synchronized(this) {
            for ((a, b) in map) {
                val ka = key(a); val kb = key(b)
                own.remove(ka)?.let { if (own[kb] == null) own[kb] = it.copy(t = System.currentTimeMillis()) }
                base.remove(ka)
                loud.remove(a)?.let { loud[b] = it }
            }
        }
        saveState(ctx); writeMine(ctx); saveLoud(ctx)
    }

    /** Schlüssel eines Liedes: Pfad relativ zum Sync-Ordner (klein) – so finden PC und Handy dasselbe Lied. */
    fun key(path: String): String {
        val root = try { PlaylistFiles.root() } catch (e: Exception) { null }
        return if (root != null && path.startsWith(root.path + "/")) path.substring(root.path.length + 1).lowercase() else path.lowercase()
    }

    fun of(path: String): Rec? { ensure(); return synchronized(this) { own[key(path)]?.takeIf { !it.empty } } }
    @Synchronized fun count(): Int = own.values.count { !it.empty }

    fun isBlocked(path: String): Boolean { ensure(); return ignoreBlocked && (path in Store.blockedTracks || path in Store.softBlockedTracks) }

    @Synchronized
    fun update(ctx: Context, paths: Collection<String>, change: (String, Rec) -> Rec) {
        load(ctx)
        for (p in paths) { val k = key(p); own[k] = change(p, own[k] ?: Rec.NONE) }
        saveState(ctx); writeMine(ctx); tick++
    }

    fun set(ctx: Context, paths: Collection<String>, change: (Rec) -> Rec) = update(ctx, paths) { _, r -> change(r) }

    /** Von Hand setzen (Feinschnitt). s/e −1 = automatisch, g null = automatisch. */
    fun setManual(ctx: Context, path: String, s: Long, e: Long, g: Double?, ok: Boolean = s >= 0 || e >= 0 || g != null) =
        set(ctx, listOf(path)) { it.copy(s = s, e = e, g = g, offTrim = false, offNorm = false, okS = ok, okG = ok) }

    /** Anfang und Ende genau so festlegen, wie sie gezeigt wurden (−1 = nichts schneiden bzw. bis zum Ende); gilt als übernommen. */
    fun setCuts(ctx: Context, t: Track, s: Long, e: Long) = set(ctx, listOf(t.path)) { it.copy(s = s, e = e, offTrim = false, okS = true) }

    /** Nur eine Schnittstelle setzen (Anfang oder Ende), die andere bleibt; gilt als übernommen. [ms] −1 = automatisch. */
    fun setCut(ctx: Context, t: Track, start: Boolean, ms: Long) {
        val raw = Trim.rawClip(t)
        set(ctx, listOf(t.path)) { cur ->
            // die andere Seite: von Hand gesetzt oder der jetzige Vorschlag
            val otherS = if (cur.s >= 0) cur.s else raw?.first?.takeIf { it > 0 } ?: -1L
            val otherE = if (cur.e >= 0) cur.e else raw?.second?.takeIf { t.durationMs > 0 && it < t.durationMs - 100 } ?: -1L
            if (start) cur.copy(s = ms, e = otherE, offTrim = false, okS = true) else cur.copy(s = otherS, e = ms, offTrim = false, okS = true)
        }
    }

    // ---- Lautheit (Messwerte, nur hier) ----
    fun lufsOf(t: Track): Double? { ensure(); return synchronized(this) { loud[t.path] }?.takeIf { it[0] == t.size.toDouble() && it[1] == t.modified.toDouble() && it[2] > -69.0 }?.get(2) }

    /** Lieder des gewählten Bereichs: Musik (ohne Hörbücher) oder nur Hörbücher/Klingeltöne – getrennt bearbeitet. */
    fun scope(books: Boolean): List<Track> =
        if (books) Library.allTracks.filter { Store.isBook(it) && !Store.isBlocked(it) } else Library.tracks

    fun measuredCount(books: Boolean = false): Int = scope(books).count { lufsOf(it) != null }

    fun gainFor(lufs: Double, peak: Double): Double {
        var g = target - lufs
        if (peak > 0) g = minOf(g, 20.0 * log10(0.891 / peak))
        return g
    }

    /** Für den Austausch mit dem PC ([MeasShare]): (LUFS, Spitze), wenn gemessen. */
    fun loudOf(t: Track): Pair<Double, Double>? {
        ensure()
        return synchronized(this) { loud[t.path] }?.takeIf { it[0] == t.size.toDouble() && it[1] == t.modified.toDouble() && it[2] > -69.0 }?.let { it[2] to it[3] }
    }

    /** Lautheit vom PC übernehmen (gleiche Datei). Danach [saveLoud]. */
    fun adoptLoud(t: Track, lufs: Double, peak: Double) {
        synchronized(this) { loud[t.path] = doubleArrayOf(t.size.toDouble(), t.modified.toDouble(), lufs, peak) }
    }

    /**
     * Nur für Vergleiche (Duplikate): alle Lieder auf dieselbe Lautheit (−20 LUFS) bringen, damit man Fassungen fair vergleicht.
     * Die Spitze bleibt unter 0 dB, höchstens +12 dB. null = noch nicht gemessen. Gespeichert wird dabei nichts.
     */
    fun compareGain(t: Track): Double? {
        ensure()
        val a = synchronized(this) { loud[t.path] }?.takeIf { it[0] == t.size.toDouble() && it[1] == t.modified.toDouble() && it[2] > -69.0 } ?: return null
        var g = -20.0 - a[2]
        if (a[3] > 0) g = minOf(g, 20.0 * kotlin.math.log10(0.98 / a[3]))
        return g.coerceIn(-24.0, 12.0)
    }

    fun autoGain(t: Track): Double? {
        ensure()
        val a = synchronized(this) { loud[t.path] }?.takeIf { it[0] == t.size.toDouble() && it[1] == t.modified.toDouble() && it[2] > -69.0 } ?: return null
        return gainFor(a[2], a[3])
    }

    /** Messen (blockierend, im Hintergrund aufrufen). Gibt true zurück, wenn etwas Neues gemessen wurde. */
    fun measure(ctx: Context, t: Track): Boolean {
        load(ctx)
        if (lufsOf(t) != null) return false
        val r = try { Loudness.measure(t.path) } catch (e: Throwable) { null }
        synchronized(this) { loud[t.path] = doubleArrayOf(t.size.toDouble(), t.modified.toDouble(), r?.lufs ?: -70.0, r?.peak ?: 0.0) }
        return true
    }

    fun saveLoud(ctx: Context) {
        try {
            val o = JSONObject()
            synchronized(this) { for ((k, v) in loud) o.put(k, org.json.JSONArray(v.toList())) }
            loudFile(ctx).writeText(o.toString())
        } catch (e: Exception) { }
        tick++
    }

    /** Wie viel dB beim Abspielen angewendet werden (von Hand oder automatisch); null = nichts. Für den Wiedergabe-Dienst. */
    fun playGainDb(t: Track): Double? {
        if (isBlocked(t.path)) return null
        val m = of(t.path)
        if (m != null && m.offNorm) return null
        m?.g?.let { return it }
        if (!autoNormalize) return null
        return autoGain(t)
    }

    // ---- Zeilen für die Liste ----
    class Row(val t: Track, val head: Long, val tail: Long, val gainDb: Double?, val lufs: Double?, val manual: Rec?, val auto: Boolean,
              val state: Int = OPEN, val score: Int = 100) {
        /** Wiedergabebereich in ms (Start, Ende). */
        val clip: Pair<Long, Long> get() = head to (t.durationMs - tail)
    }
    /** Zustand eines Vorschlags: offen, übernommen („passt so“ oder von Hand), abgelehnt (dieses Lied nie anpassen). */
    const val OPEN = 0
    const val TAKEN = 1
    const val REJECTED = 2
    /** Ab dieser Sicherheit gilt ein Vorschlag als sicher (wie bei Namen & Interpreten). */
    const val SURE = 90

    /**
     * Wie sicher ist ein Stille-Schnitt? „Stille“ heißt wirklich still (−60 dB) – kurze Schnitte sind fast immer richtig.
     * Lange Schnitte (verstecktes Lied am Ende, sehr leises Intro) bitte anhören.
     */
    fun cutScore(cutMs: Long, durMs: Long): Int {
        if (cutMs <= 0) return 100
        var s = when { cutMs <= 2_000 -> 98; cutMs <= 5_000 -> 93; cutMs <= 10_000 -> 85; cutMs <= 20_000 -> 70; else -> 50 }
        if (durMs > 0 && cutMs > durMs * 0.15) s = minOf(s, 45)
        return s
    }

    /** Wie sicher ist eine Lautstärke-Änderung? Kleine Änderungen sicher; große oder sehr leise Lieder (vielleicht gewollt leise) prüfen. */
    fun gainScore(gainDb: Double, lufs: Double?): Int {
        val a = abs(gainDb)
        var s = when { a <= 3 -> 98; a <= 6 -> 92; a <= 9 -> 80; a <= 12 -> 65; else -> 50 }
        if (lufs != null && lufs < -30) s = minOf(s, 55)
        return s
    }

    /** Vorschlag übernehmen („passt so“): Stille-Schnitt bzw. Lautstärke festlegen und als geprüft merken. */
    fun acceptRows(ctx: Context, rows: Collection<Row>, silence: Boolean) {
        val by = rows.associateBy { it.t.path }
        update(ctx, by.keys) { p, cur ->
            val r = by[p]!!
            if (silence) cur.copy(s = if (r.head > 0) r.head else -1L, e = if (r.tail > 0 && r.t.durationMs > 0) r.t.durationMs - r.tail else -1L, offTrim = false, okS = true)
            else cur.copy(g = r.gainDb, offNorm = false, okG = true)
        }
    }

    /** Ablehnen: dieses Lied bei Stille bzw. Lautstärke nie anpassen (gilt auf allen Geräten). */
    fun reject(ctx: Context, paths: Collection<String>, silence: Boolean) =
        set(ctx, paths) { if (silence) it.copy(offTrim = true, okS = false) else it.copy(offNorm = true, okG = false) }

    /** Entscheidung zurücknehmen: wieder offen (automatisch, Vorschlag neu prüfen). */
    fun reopen(ctx: Context, paths: Collection<String>, silence: Boolean) {
        // altes „nie kürzen“ nur auf diesem Gerät gleich mit aufheben
        if (silence) for (p in paths) if (p in Store.trimOff) Store.setTrimOff(ctx, p, false)
        set(ctx, paths) { if (silence) it.copy(s = -1L, e = -1L, offTrim = false, okS = false) else it.copy(g = null, offNorm = false, okG = false) }
    }

    fun silenceRow(t: Track): Row? {
        val m = of(t.path)
        val st = when { m?.offTrim == true || t.path in Store.trimOff -> REJECTED; m != null && (m.okS || m.s >= 0 || m.e >= 0) -> TAKEN; else -> OPEN }
        if (m != null && (m.s >= 0 || m.e >= 0)) {
            val start = m.s.coerceAtLeast(0L)
            val end = if (m.e > 0 && (t.durationMs <= 0 || m.e < t.durationMs - 100)) m.e else t.durationMs
            return Row(t, start, (t.durationMs - end).coerceAtLeast(0L), null, lufsOf(t), m, false, st, 100)
        }
        if (!Trim.known(t)) return if (st != OPEN) Row(t, 0L, 0L, null, lufsOf(t), m, false, st, 100) else null
        val c = Trim.rawClip(t)
        val head = c?.first ?: 0L; val tail = if (c != null) t.durationMs - c.second else 0L
        return Row(t, head, tail, null, lufsOf(t), m, true, st, minOf(cutScore(head, t.durationMs), cutScore(tail, t.durationMs)))
    }

    fun loudRow(t: Track): Row? {
        val m = of(t.path)
        val l = lufsOf(t)
        val st = when { m?.offNorm == true -> REJECTED; m != null && (m.okG || m.g != null) -> TAKEN; else -> OPEN }
        if (m?.g != null) return Row(t, 0, 0, m.g, l, m, false, st, 100)
        val a = autoGain(t) ?: return if (st != OPEN) Row(t, 0, 0, 0.0, l, m, false, st, 100) else null
        return Row(t, 0, 0, a, l, m, true, st, gainScore(a, l))
    }

    private fun usable(t: Track) = !isBlocked(t.path)

    fun silenceRows(all: Boolean, books: Boolean = false): List<Row> = scope(books).filter { usable(it) }.mapNotNull { t ->
        val r = silenceRow(t) ?: return@mapNotNull null
        // ohne Änderung nur zeigen, wenn gewünscht oder schon entschieden
        if (!all && r.state == OPEN && r.head <= 0 && r.tail <= 0) null else r
    }

    fun loudRows(all: Boolean, books: Boolean = false): List<Row> = scope(books).filter { usable(it) }.mapNotNull { t ->
        val r = loudRow(t) ?: return@mapNotNull null
        if (!all && r.state == OPEN && abs(r.gainDb ?: 0.0) < 0.5) null else r
    }

    fun commitSilence(ctx: Context, rows: Collection<Row>) = acceptRows(ctx, rows, true)

    fun commitGain(ctx: Context, rows: Collection<Row>) = acceptRows(ctx, rows, false)

    fun resetManual(ctx: Context, rows: Collection<Row>, silence: Boolean) = reopen(ctx, rows.map { it.t.path }, silence)

    fun setTrimOn(ctx: Context, paths: Collection<String>, on: Boolean) = set(ctx, paths) { it.copy(offTrim = !on) }
    fun setNormOn(ctx: Context, paths: Collection<String>, on: Boolean) = set(ctx, paths) { it.copy(offNorm = !on) }
    fun trimOn(path: String) = of(path)?.offTrim != true && path !in Store.trimOff
    fun normOn(path: String) = of(path)?.offNorm != true

    // ---- Abgleich mit dem anderen Gerät ----
    private fun dir(): File? = try { File(PlaylistFiles.root(), ".musikplayer") } catch (e: Exception) { null }

    private fun writeMine(ctx: Context) {
        if (Store.syncMode != 1) return
        val d = dir() ?: return
        try {
            val tr = JSONObject(); synchronized(this) { for ((k, v) in own) tr.put(k, v.toJson()) }
            val b = JSONObject(); synchronized(this) { for ((k, v) in base) b.put(k, v) }
            val text = JSONObject().put("device", Store.deviceId).put("tracks", tr).put("base", b)
                .also { j -> synchronized(this) { ownCfg?.let { j.put("cfg", it.toJson()) }; j.put("baseCfg", baseCfg) } }.toString()
            if (text == lastText) return
            if (!d.isDirectory && !d.mkdirs()) return
            File(d, Store.deviceId + ".cut").writeText(text); lastText = text
        } catch (e: Exception) { }
    }

    /** Neueres vom anderen Gerät übernehmen, Konflikte merken, eigene Datei schreiben. true = hier hat sich etwas geändert. */
    @Synchronized
    fun sync(ctx: Context): Boolean {
        load(ctx)
        if (Store.syncMode != 1) return false
        val d = dir() ?: return false
        var changed = false
        var takenN = 0
        var newestCfg: Cfg? = null
        val found = HashMap<String, Conflict>()
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".cut") && x.name != Store.deviceId + ".cut" && !x.name.contains("sync-conflict") }.orEmpty()) {
            val o = try { JSONObject(f.readText()) } catch (e: Exception) { continue }
            o.optJSONObject("cfg")?.let { x ->
                val c = Cfg.from(x)
                if (c.t > baseCfg && (newestCfg == null || c.t > newestCfg!!.t)) newestCfg = c
            }
            val tr = o.optJSONObject("tracks") ?: continue
            for (k in tr.keys()) {
                val theirs = Rec.from(tr.getJSONObject(k)); val key = k.lowercase()
                val b = base[key] ?: 0L
                if (theirs.t <= b) continue
                val mine = own[key]
                if (mine != null && mine.t > b && !mine.sameAs(theirs)) {
                    val cur = found[key]
                    if (cur == null || theirs.t > cur.theirs.t) found[key] = Conflict(key, mine, theirs)
                } else { own[key] = theirs; base[key] = theirs.t; changed = true; takenN++ }
            }
        }
        newestCfg?.let { c ->
            val mine = current(c.t)
            when {
                c.same(mine) -> { baseCfg = c.t; if (ownCfg == null || ownCfg!!.t < c.t) ownCfg = mine; changed = true; pending = null }
                accept -> { pending = c; takeCfg(ctx) }
                else -> if (pending?.t != c.t) { pending = c; tick++ }
            }
        }
        val keep = conflicts.filter { c -> c.key !in found && own[c.key]?.let { it.t == c.mine.t } == true }
        conflicts = (found.values + keep).sortedBy { it.key }
        TransferLog.add("Stille/Lautstärke je Lied", takenN)
        if (changed) saveState(ctx)
        writeMine(ctx)
        if (changed || conflicts.isNotEmpty()) tick++
        return changed
    }

    @Synchronized
    fun resolve(ctx: Context, c: Conflict, takeMine: Boolean) {
        if (takeMine) own[c.key] = c.mine.copy() else own[c.key] = c.theirs
        base[c.key] = c.theirs.t
        conflicts = conflicts.filter { it.key != c.key }
        saveState(ctx); writeMine(ctx); tick++
    }

    // ---- Verlauf der Lautstärke für den Feinschnitt ----
    /** [buckets] Werte 0…1 (Effektivpegel −80…0 dB) über die ganze Länge; null, wenn nicht lesbar. Blockiert – im Hintergrund aufrufen. */
    fun waveform(path: String, durMs: Long, buckets: Int = 400): FloatArray? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(path)
            var ti = -1
            for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { ti = i; break }
            if (ti < 0) return null
            ex.selectTrack(ti)
            val fmt = ex.getTrackFormat(ti)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            val total = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) / 1000 else durMs
            if (total <= 0) return null
            val c = MediaCodec.createDecoderByType(mime); codec = c
            c.configure(fmt, null, null, 0); c.start()
            var sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            var ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            var isFloat = false
            val sum = DoubleArray(buckets); val cnt = IntArray(buckets)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val deadline = System.nanoTime() + 60_000_000_000L
            while (System.nanoTime() < deadline) {
                if (!inputDone) {
                    val ii = c.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val buf = c.getInputBuffer(ii) ?: break
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) { c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { c.queueInputBuffer(ii, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val oi = c.dequeueOutputBuffer(info, 5000)
                if (oi >= 0) {
                    val ob = c.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset); ob.limit(info.offset + info.size); ob.order(ByteOrder.nativeOrder())
                        val sh = if (isFloat) null else ob.asShortBuffer(); val fl = if (isFloat) ob.asFloatBuffer() else null
                        val frames = (if (sh != null) sh.remaining() else fl!!.remaining()) / ch.coerceAtLeast(1)
                        var f = 0
                        while (f < frames) {
                            val v = if (sh != null) sh.get(f * ch).toDouble() / 32768.0 else fl!!.get(f * ch).toDouble()
                            val ms = info.presentationTimeUs / 1000 + f * 1000L / sr
                            val k = (ms * buckets / total).toInt().coerceIn(0, buckets - 1)
                            sum[k] += v * v; cnt[k]++
                            f += 8   // jeder 8. Wert reicht für den Verlauf
                        }
                    }
                    c.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = c.outputFormat
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = of.containsKey(MediaFormat.KEY_PCM_ENCODING) && of.getInteger(MediaFormat.KEY_PCM_ENCODING) == 4
                }
            }
            return FloatArray(buckets) { k -> if (cnt[k] == 0) 0f else ((20.0 * log10(sqrt(sum[k] / cnt[k]).coerceAtLeast(1e-5)) + 80.0) / 80.0).coerceIn(0.0, 1.0).toFloat() }
        } catch (e: Throwable) { return null } finally {
            try { codec?.stop() } catch (e: Exception) { }
            try { codec?.release() } catch (e: Exception) { }
            try { ex.release() } catch (e: Exception) { }
        }
    }
}
