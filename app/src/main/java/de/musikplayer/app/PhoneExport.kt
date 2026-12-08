package de.musikplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * „Prüfdaten exportieren“ (wie am PC, gleicher Aufbau, Feld „geraet“ = „Smartphone“): alles aus dem Aufräumen und den Erkennungen
 * in einer JSON-Datei in „Downloads“ – zum Weitergeben, um die Erkennung zu prüfen und zu verbessern. Keine Audiodaten.
 */
object PhoneExport {
    private fun rel(path: String): String = try { val r = PlaylistFiles.root().path + "/"; if (path.startsWith(r)) path.removePrefix(r) else path } catch (e: Exception) { path }

    fun build(ctx: Context, tracks: List<Track>, books: List<Track>, dupes: List<DupGroup>?, combos: List<Library.Combo>, step: (String) -> Unit): JSONObject {
        val bookPaths = books.map { it.path }.toHashSet()
        step("Lieder …")
        val songs = JSONArray()
        for (t in tracks + books) {
            val idc = IdentityCheck.of(t.path)
            val prop = Library.proposedFileName(t).substringBeforeLast('.')
            val cur = t.fileName.substringBeforeLast('.')
            songs.put(JSONObject()
                .put("pfad", rel(t.path))
                .put("tag", JSONObject().put("interpret", t.tagArtist).put("album", t.album))
                .put("festerInterpret", if (t.manual) t.artist else JSONObject.NULL)
                .put("app", JSONObject().put("interpret", t.artist).put("titel", t.title).put("album", t.albumName).put("genres", JSONArray(Genres.of(t))))
                .put("namensvorschlag", if (prop == cur) JSONObject.NULL else JSONObject().put("name", prop).put("unsicher", Library.proposalUnsure(t)))
                .put("erkennung", JSONObject().put("sicherheit", t.idScore).put("grund", t.idNote).put("vorschlagInterpret", t.artistProposal ?: JSONObject.NULL))
                .put("musicbrainz", idc?.let { JSONObject().put("interpret", it.artist).put("titel", it.title).put("sicherheit", it.score) } ?: JSONObject.NULL)
                .put("schlagwoerter", JSONArray(Tags.termsOf(t.artist, t.albumName).sorted().take(25)))
                .put("hoerbuch", t.path in bookPaths)
                .put("dauerS", t.durationMs / 1000))
        }

        step("Namen & Interpreten …")
        val names = JSONArray()
        for (t in Library.renameCandidates()) {
            val s = nameScore(t)
            names.put(JSONObject().put("pfad", rel(t.path)).put("jetzt", t.fileName.substringBeforeLast('.')).put("neu", proposedBase(t))
                .put("interpretTag", t.tagArtist).put("interpretNeu", newArtistOf(t) ?: JSONObject.NULL)
                .put("sicherheit", s).put("sicher", s >= Identity.SURE).put("grund", t.idNote))
        }

        step("Ohne Interpret, Einsortieren, Kombi-Ordner …")
        val unknown = JSONArray(tracks.filter { it.artist == UNKNOWN_ARTIST || it.artist.isBlank() }.map { rel(it.path) })
        val folders = JSONArray(Library.folders().map { f -> JSONObject().put("ordner", rel(f.path)).put("lieder", f.count).put("ohneInterpret", f.unknownCount).put("vorschlag", f.suggestion ?: JSONObject.NULL).put("zugeordnet", f.assigned ?: JSONObject.NULL) })
        val sort = JSONArray(Library.sortCandidates().map { JSONObject().put("pfad", rel(it.path)).put("interpret", it.artist) })
        val combosJ = JSONArray(combos.map { c -> JSONObject().put("ordner", rel(c.dir.path)).put("ziel", rel(c.target.path)).put("dateien", c.tracks.size) })

        step("Alben …")
        val albs = AlbumCheck.mergedAlbums(tracks)
        fun albJ(a: AlbumCheck.Alb) = JSONObject().put("interpret", a.artist).put("album", a.name).put("lieder", JSONArray(a.tracks.map { it.title }))
        val similar = JSONArray(AlbumCheck.similarGroups(albs).map { g ->
            val m = AlbumCheck.groupMatch(g)
            JSONObject().put("prozent", m.percent).put("name", m.name).put("gleicheTitel", m.titles)
                .put("entschieden", AlbumOk.isOk(AlbumOk.group(g.map { it.artist to it.name }))).put("alben", JSONArray(g.map { albJ(it) }))
        })
        val singles = JSONArray(albs.filter { it.tracks.size == 1 }.map { albJ(it).put("behalten", AlbumOk.isOk(AlbumOk.single(it.artist, it.name))).put("auffaellig", AlbumCheck.oddSingle(it.name) ?: JSONObject.NULL) })

        step("Duplikate …")
        val dupesJ: Any = dupes?.let { gs ->
            JSONArray(gs.map { g ->
                JSONObject().put("stufe", g.level).put("sicherheit", g.confidence).put("art", g.reason).put("empfehlung", g.recommend).put("albumVariante", g.albumVariant)
                    .put("dateien", JSONArray(g.tracks.map { t -> JSONObject().put("pfad", rel(t.path)).put("interpret", t.artist).put("titel", t.title).put("dauerS", t.durationMs / 1000).put("notiz", g.notes[t.path] ?: JSONObject.NULL) }))
            })
        } ?: "nicht berechnet – erst unter Aufräumen › Duplikate suchen lassen, dann exportieren"

        return JSONObject()
            .put("format", "musikplayer-analyse").put("version", 1).put("geraet", "Smartphone")
            .put("erstellt", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.GERMANY).format(Date())).put("app", Updater.installedName(ctx))
            .put("hinweis", "Prüfdaten aus Aufräumen und Erkennung. Enthält Pfade und Namen deiner Musik, keine Audiodaten.")
            .put("einstellungen", JSONObject().put("sicherAb", Identity.SURE).put("namenFilter", JSONArray(Store.stripStrings)))
            .put("zusammenfassung", JSONObject()
                .put("lieder", tracks.size).put("hoerbuecher", books.size).put("namenUndInterpreten", names.length())
                .put("davonSicher", (0 until names.length()).count { names.getJSONObject(it).getBoolean("sicher") })
                .put("ohneInterpret", unknown.length()).put("einsortieren", sort.length()).put("kombiOrdner", combosJ.length())
                .put("aehnlicheAlben", similar.length()).put("albenMitEinemTitel", singles.length())
                .put("albenMitEinemTitelAuffaellig", albs.count { it.tracks.size == 1 && AlbumCheck.oddSingle(it.name) != null })
                .put("duplikatGruppen", (dupesJ as? JSONArray)?.length() ?: JSONObject.NULL))
            .put("namenUndInterpreten", names)
            .put("ohneInterpret", unknown)
            .put("ordnerOhneInterpret", folders)
            .put("einsortieren", sort)
            .put("kombiOrdner", combosJ)
            .put("alben", JSONObject().put("aehnlich", similar).put("einTitel", singles))
            .put("duplikate", dupesJ)
            .put("lieder", songs)
    }

    fun save(ctx: Context, json: JSONObject): String {
        val name = "Musikplayer-Pruefdaten-Smartphone-" + SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMANY).format(Date()) + ".json"
        val text = json.toString(1)
        return if (ProtocolExport.saveText(ctx, name, "application/json", text) != null) "Gespeichert in Downloads: $name (${text.length / 1024} KB)"
        else "Prüfdaten konnten nicht gespeichert werden"
    }
}
