package de.musikplayer.desktop

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * „Prüfdaten exportieren“: alles aus dem Aufräumen und den Erkennungen in EINER Datei (JSON, gut lesbar eingerückt) –
 * zum Weitergeben an Claude, um die Erkennung (Namen, Interpreten, Alben, Duplikate, Textsuche) zu prüfen und zu verbessern.
 * Enthält Dateipfade und Namen deiner Musik, keine Audiodaten. Gleicher Aufbau wie am Smartphone (Feld „geraet“ unterscheidet).
 */
object PcExport {
    private fun day() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.GERMANY).format(Date())

    private fun res(r: Identity.Result?): Any = r?.let { JSONObject().put("interpret", it.artist).put("titel", it.title ?: JSONObject.NULL).put("sicherheit", it.score).put("grund", it.reason) } ?: JSONObject.NULL

    /** Baut die Daten (dauert bei großen Bibliotheken ein paar Sekunden – nicht im Hauptfaden). [step] meldet den Fortschritt. */
    fun build(lib: RLibrary, step: (String) -> Unit): JSONObject {
        val pcs = PcLibrary.tracks
        val rByRel = (lib.tracks + lib.books).associateBy { it.rel.lowercase() }
        val bookRels = lib.books.map { it.rel.lowercase() }.toHashSet()
        val known = Identity.Known(pcs.map { it.artist }.filter { it.isNotBlank() && Identity.stripChannel(it) == null } + pcs.mapNotNull { PcShared.of(it.rel)?.artist })

        step("Lieder …")
        val songs = JSONArray()
        for (t in pcs) {
            val r = rByRel[t.rel.lowercase()]
            val base = t.fileName.substringBeforeLast('.')
            val manual = PcShared.of(t.rel)?.artist?.ifBlank { null }
            val idc = PcIdentityCheck.of(t.rel)
            songs.put(JSONObject()
                .put("pfad", t.rel)
                .put("tag", JSONObject().put("interpret", t.artist).put("titel", t.title).put("album", t.album))
                .put("festerInterpret", manual ?: JSONObject.NULL)
                .put("app", if (r == null) JSONObject.NULL else JSONObject().put("interpret", r.artist).put("titel", r.title).put("album", r.album)
                    .put("genres", JSONArray(r.genres.ifEmpty { r.genre.split(" · ").filter { it.isNotBlank() } })).put("genresSelbst", r.genresManual))
                .put("namensvorschlag", if (r?.proposal == null) JSONObject.NULL else JSONObject().put("name", r.proposal).put("unsicher", r.proposalUnsure).put("vergeben", r.proposalTaken))
                .put("erkennung", if (manual != null) JSONObject.NULL else res(Identity.resolve(t.artist.ifBlank { null }, t.title, base, known)))
                .put("musicbrainz", idc?.let { JSONObject().put("interpret", it.artist).put("titel", it.title).put("sicherheit", it.score).put("abgelehnt", it.rejected).put("vomAnderenGeraet", it.shared) } ?: JSONObject.NULL)
                .put("schlagwoerter", JSONArray(PcTags.termsOf(r?.artist ?: t.artist, t.album).sorted().take(25)))
                .put("hoerbuch", t.rel.lowercase() in bookRels)
                .put("dauerS", t.durationMs / 1000))
        }

        step("Namen & Interpreten …")
        val names = JSONArray()
        for (c in PcNameCheck.find(lib)) names.put(JSONObject()
            .put("pfad", c.pc.rel).put("jetzt", c.pc.fileName.substringBeforeLast('.')).put("neu", c.newName ?: JSONObject.NULL)
            .put("interpretTag", c.oldArtist).put("interpretNeu", c.newArtist ?: JSONObject.NULL)
            .put("sicherheit", c.score).put("sicher", c.score >= Identity.SURE).put("grund", c.why).put("nameVergeben", c.taken))

        step("Interpret prüfen …")
        fun idList(l: List<Pair<PcTrack, PcIdentityCheck.R>>) = JSONArray().also { a ->
            for ((t, r) in l) a.put(JSONObject().put("pfad", t.rel).put("tagInterpret", t.artist).put("tagTitel", t.title)
                .put("vorschlagInterpret", r.artist).put("vorschlagTitel", r.title).put("sicherheit", r.score))
        }
        val identity = JSONObject().put("geprueft", PcIdentityCheck.checkedCount()).put("vonGesamt", PcIdentityCheck.eligible().size)
            .put("vorschlaege", idList(PcIdentityCheck.suggestions())).put("abgelehnt", idList(PcIdentityCheck.rejectedList()))

        step("Ohne Interpret, Einsortieren, Kombi-Ordner …")
        val unknown = JSONArray(PcNameCheck.unknown(lib).map { it.rel })
        val sort = JSONArray().also { a -> for ((t, ar, f) in PcNameCheck.sortCandidates()) a.put(JSONObject().put("pfad", t.rel).put("interpret", ar).put("zielordner", f)) }
        val root = PcLibrary.dir
        fun relOf(f: File) = root?.let { f.relativeTo(it).path.replace('\\', '/') } ?: f.path
        val combos = JSONArray().also { a -> for (c in PcCombos.find()) a.put(JSONObject().put("ordner", relOf(c.dir)).put("ziel", relOf(c.target)).put("dateien", c.tracks.size)) }

        step("Alben …")
        val albs = PcAlbumCheck.mergedAlbums(lib.tracks)
        fun albJ(a: PcAlbumCheck.Alb) = JSONObject().put("interpret", a.artist).put("album", a.name).put("lieder", JSONArray(a.tracks.map { it.title }))
        val similar = JSONArray().also { arr ->
            for (g in PcAlbumCheck.similarGroups(albs)) {
                val m = PcAlbumCheck.groupMatch(g)
                arr.put(JSONObject().put("prozent", m.percent).put("name", m.name).put("gleicheTitel", m.titles)
                    .put("entschieden", AlbumOk.isOk(AlbumOk.group(g.map { it.artist to it.name }))).put("alben", JSONArray(g.map { albJ(it) })))
            }
        }
        val singles = JSONArray(albs.filter { it.tracks.size == 1 }.map { albJ(it).put("behalten", AlbumOk.isOk(AlbumOk.single(it.artist, it.name))).put("auffaellig", PcAlbumCheck.oddSingle(it.name) ?: JSONObject.NULL) })

        step("Duplikate …")
        val dupes = PcDupes.groups?.let { gs ->
            JSONArray(gs.map { g ->
                JSONObject().put("stufe", g.level).put("sicherheit", g.confidence).put("art", g.label).put("empfehlung", g.recommend).put("ignoriert", PcDupes.ignored(g))
                    .put("dateien", JSONArray(g.tracks.map { t -> JSONObject().put("pfad", t.rel).put("interpret", t.artist).put("titel", t.title).put("dauerS", t.durationMs / 1000).put("notiz", g.notes[t.rel] ?: JSONObject.NULL) }))
            })
        } ?: JSONObject.NULL

        return JSONObject()
            .put("format", "musikplayer-analyse").put("version", 1).put("geraet", "PC").put("erstellt", day()).put("app", BuildInfo.VERSION)
            .put("hinweis", "Prüfdaten aus Aufräumen und Erkennung. Enthält Pfade und Namen deiner Musik, keine Audiodaten.")
            .put("einstellungen", JSONObject().put("sicherAb", Identity.SURE).put("namenFilter", JSONArray(PcShared.strip)))
            .put("zusammenfassung", JSONObject()
                .put("lieder", pcs.size).put("hoerbuecher", lib.books.size).put("namenUndInterpreten", names.length())
                .put("davonSicher", (0 until names.length()).count { names.getJSONObject(it).getBoolean("sicher") })
                .put("interpretPruefenVorschlaege", identity.getJSONArray("vorschlaege").length())
                .put("ohneInterpret", unknown.length()).put("einsortieren", sort.length()).put("kombiOrdner", combos.length())
                .put("aehnlicheAlben", similar.length()).put("albenMitEinemTitel", singles.length())
                .put("albenMitEinemTitelAuffaellig", albs.count { it.tracks.size == 1 && PcAlbumCheck.oddSingle(it.name) != null })
                .put("duplikatGruppen", (dupes as? JSONArray)?.length() ?: JSONObject.NULL))
            .put("namenUndInterpreten", names)
            .put("interpretPruefen", identity)
            .put("ohneInterpret", unknown)
            .put("einsortieren", sort)
            .put("kombiOrdner", combos)
            .put("alben", JSONObject().put("aehnlich", similar).put("einTitel", singles))
            .put("duplikate", dupes)
            .put("lieder", songs)
    }

    /** In „Downloads“ speichern und den Ordner öffnen; Rückgabe: Meldung. */
    fun saveToDownloads(json: JSONObject): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMANY).format(Date())
        val down = File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))
        return try {
            val f = File(down, "Musikplayer-Pruefdaten-PC-$stamp.json")
            f.writeText(json.toString(1), Charsets.UTF_8)
            try { java.awt.Desktop.getDesktop().open(down) } catch (x: Exception) { }
            "Gespeichert in Downloads: ${f.name} (${f.length() / 1024} KB)"
        } catch (x: Exception) { AppLog.e("Export", "Prüfdaten speichern fehlgeschlagen", x); "Prüfdaten konnten nicht gespeichert werden" }
    }

    /** Mit großem Balken: bauen, speichern, Meldung zeigen. */
    fun run() = PcBusy.run("Prüfdaten exportieren") { p ->
        if (PcDupes.groups == null) { p("Duplikate werden gesucht …", 0, 0); PcDupes.scan(); while (PcDupes.busy || PcDupes.groups == null) { kotlinx.coroutines.delay(300); if (!PcDupes.busy && PcDupes.groups == null) break } }
        val lib = Local.library ?: PhoneLink.library ?: RLibrary(emptyList(), emptyList())   // im Hauptfaden holen
        val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            build(lib) { s -> p(s, 0, 0) }
        }
        p("Datei wird gespeichert …", 0, 0)
        PhoneLink.message = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveToDownloads(json) }
    }
}
