package de.musikplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File

/**
 * Gemeinsame Schnitte und Lautstärke je Lied – Gegenstück zu AdjustShared am Handy (gleiches Dateiformat).
 * Datei „.musikplayer/<Geräte-Id>.cut“ im Sync-Ordner; jedes Gerät schreibt nur seine eigene.
 * Je Lied: eigener Start/Ende (ms, −1 = automatisch), eigene Lautstärke (dB), „nie kürzen“, „nie angleichen“.
 * Neueres gewinnt. Haben beide Geräte dasselbe Lied seit dem letzten Abgleich verschieden geändert, ist es ein Konflikt:
 * Es gilt vorerst die eigene Änderung, und der Konflikt steht zur Entscheidung in den Optionen.
 */
object AdjShared {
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
            if (g != null) { if (isNotEmpty()) append(" · "); append(String.format(java.util.Locale.GERMANY, "%+.1f dB", g)) }
            if (offTrim) { if (isNotEmpty()) append(" · "); append("nie kürzen") }
            if (offNorm) { if (isNotEmpty()) append(" · "); append("nie angleichen") }
            if (isEmpty()) append("automatisch")
        }
        companion object {
            val NONE = Rec(-1, -1, null, false, false, 0L)
            fun from(x: JSONObject) = Rec(x.optLong("s", -1), x.optLong("e", -1), if (x.isNull("g") || !x.has("g")) null else x.optDouble("g"), x.optBoolean("ot"), x.optBoolean("on"), x.optLong("t"),
                x.optBoolean("ks"), x.optBoolean("kg"))
        }
    }
    class Conflict(val rel: String, val mine: Rec, val theirs: Rec)

    /** Gemeinsame Schalter (gelten auf PC und Handy gleich): Stille überspringen, Lautstärke angleichen, Gesperrte ignorieren, automatisch übernehmen. */
    class Cfg(val skip: Boolean, val norm: Boolean, val ign: Boolean, val accept: Boolean, val t: Long) {
        fun same(o: Cfg) = skip == o.skip && norm == o.norm && ign == o.ign && accept == o.accept
        fun toJson(): JSONObject = JSONObject().put("skip", skip).put("norm", norm).put("ign", ign).put("acc", accept).put("t", t)
        /** Unterschiede zu [o] als Zeilen, z. B. „Stille überspringen: an → aus“. */
        fun diffTo(o: Cfg): List<String> = buildList {
            fun w(b: Boolean) = if (b) "an" else "aus"
            if (skip != o.skip) add("Stille überspringen: ${w(skip)} → ${w(o.skip)}")
            if (norm != o.norm) add("Lautstärke angleichen: ${w(norm)} → ${w(o.norm)}")
            if (ign != o.ign) add("Gesperrte ignorieren: ${w(ign)} → ${w(o.ign)}")
            if (accept != o.accept) add("Einstellungen automatisch übernehmen: ${w(accept)} → ${w(o.accept)}")
        }
        companion object { fun from(x: JSONObject) = Cfg(x.optBoolean("skip", true), x.optBoolean("norm"), x.optBoolean("ign", true), x.optBoolean("acc"), x.optLong("t")) }
    }

    /** „Einstellungen anderer Geräte automatisch übernehmen“ (Optionen › Stille & Lautstärke, wird selbst auch abgeglichen). */
    var accept by mutableStateOf(false)
    /** Änderung eines anderen Geräts, die noch auf Entscheidung wartet (null = nichts offen). */
    var pending by mutableStateOf<Cfg?>(null)
        private set
    private var ownCfg: Cfg? = null
    private var baseCfg = 0L

    private fun current(t: Long) = Cfg(PcAdjust.skipSilence, PcAdjust.normalize, PcAdjust.ignoreBlocked, accept, t)

    /** Nach jeder Änderung eines Schalters am PC aufrufen: wird mit Zeitstempel veröffentlicht. */
    @Synchronized fun cfgChanged() { ownCfg = current(System.currentTimeMillis()); pending = null; write(); tick++ }

    /** Was das andere Gerät gesetzt hat übernehmen. */
    @Synchronized fun takeCfg() {
        val c = pending ?: return
        PcAdjust.skipSilence = c.skip; PcAdjust.normalize = c.norm; PcAdjust.ignoreBlocked = c.ign; accept = c.accept
        PcAdjust.save(); PcAdjust.tick2()
        ownCfg = Cfg(c.skip, c.norm, c.ign, c.accept, c.t); baseCfg = c.t; pending = null; write(); tick++
    }

    /** Die eigene Einstellung behalten (wird zur neueren; das andere Gerät fragt dann ggf. nach). */
    @Synchronized fun keepCfg() {
        val c = pending ?: return
        baseCfg = c.t; ownCfg = current(System.currentTimeMillis()); pending = null; write(); tick++
    }

    private fun secs(ms: Long) = String.format(java.util.Locale.GERMANY, "%.1f s", ms / 1000.0)

    var tick by mutableStateOf(0)
        private set
    var conflicts by mutableStateOf<List<Conflict>>(emptyList())
        private set

    private val own = HashMap<String, Rec>()
    private val base = HashMap<String, Long>()
    private var loadedFor: String? = null
    private var lastText = ""

    private fun dir(): File? = PcLibrary.dir?.let { File(it, ".musikplayer") }
    private fun ownFile(): File? = dir()?.let { File(it, Prefs.pcId + ".cut") }

    /** Was für dieses Lied gilt (eigene oder übernommene Angabe); null = nichts. */
    @Synchronized fun of(rel: String): Rec? = own[rel.lowercase()]?.takeIf { !it.empty }

    @Synchronized fun count(): Int = own.values.count { !it.empty }

    /** Am PC ändern (sofort gespeichert und verteilt). */
    @Synchronized
    fun set(rels: Collection<String>, change: (Rec) -> Rec) {
        for (r in rels) { val k = r.lowercase(); own[k] = change(own[k] ?: Rec.NONE) }
        write(); tick++
    }

    /** Wie [set], aber die Änderung kennt das Lied (für viele Lieder mit je eigenen Werten, eine Speicherung). */
    @Synchronized
    fun update(rels: Collection<String>, change: (String, Rec) -> Rec) {
        for (r in rels) { val k = r.lowercase(); own[k] = change(r, own[k] ?: Rec.NONE) }
        write(); tick++
    }

    /**
     * Datei umbenannt/verschoben: Entscheidung mitnehmen (vorher ging sie dabei verloren – übernommene oder abgelehnte
     * Vorschläge tauchten dann wieder als offen auf).
     */
    @Synchronized
    fun remap(from: String, to: String) {
        val a = from.lowercase(); val b = to.lowercase()
        own.remove(a)?.let { if (own[b] == null) own[b] = it.copy(t = System.currentTimeMillis()) }
        base.remove(a)
        write(); tick++
    }

    /** Einlesen/Abgleichen: Start, alle 30 s, nach Sync. */
    @Synchronized
    fun reload() {
        val d = dir() ?: return
        if (loadedFor != d.path) {
            own.clear(); base.clear(); loadedFor = d.path
            try {
                ownFile()?.takeIf { it.isFile }?.let { f ->
                    val o = JSONObject(f.readText())
                    o.optJSONObject("tracks")?.let { tr -> for (k in tr.keys()) own[k] = Rec.from(tr.getJSONObject(k)) }
                    o.optJSONObject("base")?.let { b -> for (k in b.keys()) base[k] = b.optLong(k) }
                    o.optJSONObject("cfg")?.let { ownCfg = Cfg.from(it) }
                    baseCfg = o.optLong("baseCfg"); accept = ownCfg?.accept ?: false
                }
            } catch (e: Exception) { }
        }
        var changed = false
        var takenN = 0
        var newestCfg: Cfg? = null
        val found = HashMap<String, Conflict>()
        for (f in d.listFiles { x -> x.isFile && x.name.endsWith(".cut") && x.name != Prefs.pcId + ".cut" && !x.name.contains("sync-conflict") }.orEmpty()) {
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
                } else {
                    own[key] = theirs; base[key] = theirs.t; changed = true; takenN++
                }
            }
        }
        newestCfg?.let { c ->
            val mine = current(c.t)
            when {
                c.same(mine) -> { baseCfg = c.t; if (ownCfg == null || ownCfg!!.t < c.t) ownCfg = mine; changed = true; pending = null }
                accept -> { pending = c; takeCfg() }
                else -> if (pending?.t != c.t) { pending = c; tick++ }
            }
        }
        // Konflikte: neu gefundene + noch offene (die inzwischen nicht gelöst wurden)
        val keep = conflicts.filter { c -> c.rel !in found && own[c.rel]?.let { it.t == c.mine.t } == true }
        conflicts = (found.values + keep).sortedBy { it.rel }
        TransferLog.add("Stille/Lautstärke je Lied", takenN)
        if (changed) { write(); tick++ } else if (conflicts.isNotEmpty()) tick++
    }

    /** Konflikt entscheiden: die eigene Version behalten (wird dann die neuere) oder die des Handys übernehmen. */
    @Synchronized
    fun resolve(c: Conflict, takeMine: Boolean) {
        if (takeMine) own[c.rel] = c.mine.copy() else own[c.rel] = c.theirs
        base[c.rel] = c.theirs.t
        conflicts = conflicts.filter { it.rel != c.rel }
        write(); tick++
    }

    private fun write() {
        val f = ownFile() ?: return
        try {
            val tr = JSONObject(); for ((k, v) in own) tr.put(k, v.toJson())
            val b = JSONObject(); for ((k, v) in base) b.put(k, v)
            val text = JSONObject().put("device", Prefs.pcId).put("tracks", tr).put("base", b).also { j -> ownCfg?.let { j.put("cfg", it.toJson()) }; j.put("baseCfg", baseCfg) }.toString()
            if (text == lastText) return
            f.parentFile.mkdirs(); f.writeText(text); lastText = text
        } catch (e: Exception) { }
    }
}
