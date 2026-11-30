package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * „Eingang“: neue Musik am PC in den Unterordner „Eingang“ des Musikordners legen. Syncthing lässt ihn aus (.stignore),
 * die App prüft jedes Lied per Klang-ID gegen die Bibliothek: Neues kommt nach „Interpret\Album\“ (dann erst geht es ans Handy),
 * Doppeltes wartet auf deine Entscheidung. Nichts wird ohne dich gelöscht (Löschen = Windows-Papierkorb).
 */
object Inbox {
    const val NAME = "Eingang"

    /** Neues Lied, das es (wahrscheinlich) schon gibt – oder dessen Name schon vergeben ist ([dupOf] null). */
    class Item(val file: File, val tags: PcTrack, val dupOf: PcTrack?, val how: String)

    var pending by mutableStateOf<List<Item>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var info by mutableStateOf<String?>(null)
        private set
    var dialog by mutableStateOf(false)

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

    /** „Sync“ unten links: Musikordner neu einlesen, Eingang prüfen, Handy-Bibliothek neu holen. */
    fun sync() {
        if (busy) return
        PhoneLink.message = "Sync: Musikordner wird neu eingelesen …"
        PcLibrary.rescan {
            check(showDialog = true)
            PhoneLink.loadLibrary()
            if (Prefs.syncMode == 1) scope.launch(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
        }
    }

    /** Läuft im Hintergrund, solange die App offen ist: alle 30 s schauen, ob etwas im Eingang liegt. */
    private var watching = false
    fun startWatching() {
        if (watching) return
        watching = true
        scope.launch {
            delay(5000)
            ensure()
            while (true) {
                if (!busy && files().any { f -> pending.none { it.file == f } }) check(showDialog = false)
                delay(30_000)
            }
        }
    }

    private fun files(): List<File> {
        val d = dir()?.takeIf { it.isDirectory } ?: return emptyList()
        return d.walkTopDown().maxDepth(6).filter { PcLibrary.isAudio(it) }.toList()
    }

    /** Eingang prüfen. */
    fun check(showDialog: Boolean) {
        if (busy) return
        ensure()
        busy = true
        scope.launch {
            // Klang-IDs der Bibliothek müssen fertig sein, sonst würde Doppeltes durchrutschen
            while (PcSoundPrints.running || PcLibrary.scanning) { info = "Warte auf Klang-IDs der Bibliothek …"; delay(1500) }
            val (moved, waiting) = withContext(Dispatchers.IO) { run() }
            busy = false
            info = null
            if (moved > 0) {
                PhoneLink.message = "$moved neue Lieder aus dem Eingang übernommen"
                PcLibrary.rescan()
                if (Prefs.syncMode == 1) launch(Dispatchers.IO) { Syncthing.rescan(PcLibrary.dir?.path) }
            } else if (showDialog && waiting == 0) PhoneLink.message = "Sync fertig – nichts Neues im Eingang"
            if (waiting > 0 && showDialog) dialog = true
        }
    }

    /** (übernommen, wartet auf Entscheidung) */
    private fun run(): Pair<Int, Int> {
        val known = PcSoundPrints.known()
        val byKey = known.mapNotNull { (t, e) -> e.key?.let { it to t } }.toMap()
        val withFp = known.filter { it.second.fp.isNotEmpty() }
        val index = SoundId.Index(withFp.map { it.second.fp })
        val out = ArrayList<Item>()
        var moved = 0
        val list = files()
        for ((i, f) in list.withIndex()) {
            info = "Eingang: ${i + 1} von ${list.size} prüfen"
            val already = pending.firstOrNull { it.file == f }
            if (already != null) { out += already; continue }
            val tags = PcLibrary.readFile(f)
            val key = SoundId.audioKey(f)
            val same = key?.let { byKey[it] }
            if (same != null) { out += Item(f, tags, same, "Gleiche Datei"); continue }
            val fp = PcSoundPrints.fingerprint(f, tags.durationMs)
            val m = if (fp.isNotEmpty()) index.best(fp) else null
            if (m != null && m.likely) {
                out += Item(f, tags, withFp[m.item].first, if (m.sure) "Gleicher Klang" else "Klingt sehr ähnlich")
                continue
            }
            val target = targetFor(f, tags) ?: continue
            if (target.exists()) { out += Item(f, tags, null, "Name schon vergeben"); continue }
            if (move(f, target)) moved++
        }
        pending = out
        cleanEmpty()
        return moved to out.size
    }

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
        f.renameTo(to) || run { f.copyTo(to); f.delete(); true }
    } catch (e: Exception) { false }

    private fun cleanEmpty() {
        val d = dir() ?: return
        d.walkBottomUp().filter { it.isDirectory && it != d }.forEach { if (it.listFiles()?.isEmpty() == true) it.delete() }
    }

    private fun trash(f: File): Boolean = try {
        if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.MOVE_TO_TRASH)) java.awt.Desktop.getDesktop().moveToTrash(f)
        else f.delete()
    } catch (e: Exception) { false }

    private fun done(it: Item, msg: String) {
        pending = pending - it
        if (pending.isEmpty()) dialog = false
        PhoneLink.message = msg
        cleanEmpty()
        PcLibrary.rescan()
    }

    /** Neue verwerfen (in den Windows-Papierkorb). */
    fun discard(it: Item) { if (trash(it.file)) done(it, "Neue Datei in den Papierkorb gelegt") else PhoneLink.message = "Ließ sich nicht löschen" }

    /** Neue behalten, alte ersetzen: alte in den Papierkorb (am Handy per Syncthing 30 Tage im Papierkorb), neue an ihren Platz. */
    fun replace(it: Item) {
        val oldT = it.dupOf ?: return
        val old = PcLibrary.fileOf(oldT) ?: return
        // gleicher Name (mit neuer Endung) am alten Ort – so bleiben Playlists am Handy möglichst erhalten
        val to = File(old.parentFile, old.nameWithoutExtension + "." + it.file.extension)
        if (!trash(old)) { PhoneLink.message = "Alte Datei ließ sich nicht löschen"; return }
        if (move(it.file, to)) done(it, "Ersetzt: ${to.name}") else PhoneLink.message = "Verschieben ging nicht"
    }

    /** Beide behalten: neue mit freiem Namen in die Bibliothek. */
    fun keepBoth(it: Item) {
        val base = targetFor(it.file, it.tags) ?: return
        var to = base; var n = 2
        while (to.exists()) { to = File(base.parentFile, base.nameWithoutExtension + " ($n)." + base.extension); n++ }
        if (move(it.file, to)) done(it, "Übernommen: ${to.name}") else PhoneLink.message = "Verschieben ging nicht"
    }

    fun openFolder() { ensure()?.let { try { java.awt.Desktop.getDesktop().open(it) } catch (e: Exception) { } } }
}

/** Unten links in der Leiste: „Sync“ (mit Zahl, wenn im Eingang etwas auf dich wartet). */
@Composable
fun SyncRailItem() {
    NavigationRailItem(
        selected = false,
        onClick = { if (Inbox.pending.isNotEmpty() && !Inbox.busy) Inbox.dialog = true else Inbox.sync() },
        icon = {
            BadgedBox(badge = { if (Inbox.pending.isNotEmpty()) Badge { Text("${Inbox.pending.size}") } }) {
                Icon(Icons.Filled.Sync, "Sync", tint = if (Inbox.busy || PcLibrary.scanning) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        label = { Text(if (Inbox.busy || PcLibrary.scanning) "Läuft …" else "Sync") }
    )
    LaunchedEffect(Unit) { Inbox.startWatching() }
}

private fun quality(t: PcTrack): String {
    val kbps = if (t.durationMs > 0) (t.size * 8 / t.durationMs).toInt() else 0
    val mb = "%.1f MB".format(t.size / 1048576.0)
    return listOf(t.fileName.substringAfterLast('.', "").uppercase(), if (kbps > 0) "$kbps kbit/s" else null, fmt(t.durationMs), mb).filterNotNull().joinToString(" · ")
}

/** Entscheidung für doppelte neue Lieder: beide Versionen nebeneinander, bessere Qualität mit ★. */
@Composable
fun InboxDialogHost() {
    if (!Inbox.dialog) return
    AlertDialog(
        onDismissRequest = { Inbox.dialog = false },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Neu im Eingang · ${Inbox.pending.size} prüfen", Modifier.weight(1f))
                InfoButton(
                    "Eingang",
                    "Neue Musik am PC in den Ordner „Eingang“ im Musikordner legen. Syncthing lässt ihn aus. Die App prüft jedes Lied per Klang-ID: " +
                        "Neues kommt nach „Interpret\\Album“ und geht dann ans Handy. Gibt es das Lied schon, entscheidest du hier.\n\n" +
                        "Löschen heißt: in den Windows-Papierkorb. Ersetzt du ein Lied, liegt das alte am Handy 30 Tage im Syncthing-Papierkorb.\n\n" +
                        "Die App schaut alle 30 Sekunden in den Eingang, „Sync“ unten links prüft sofort."
                )
            }
        },
        text = {
            Column(Modifier.width(680.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Inbox.info?.let { Text(it, color = ORANGE) }
                for (item in Inbox.pending) {
                    val old = item.dupOf
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${item.how}: ${item.tags.artist.ifBlank { "?" }} – ${item.tags.title}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val newBetter = old != null && item.tags.size * maxOf(old.durationMs, 1) > old.size * maxOf(item.tags.durationMs, 1)
                        Text("Neu: ${item.file.name}  ·  ${quality(item.tags)}" + if (newBetter) "  ★" else "", style = MaterialTheme.typography.bodySmall, color = if (newBetter) ORANGE else MaterialTheme.colorScheme.onSurface)
                        if (old != null) Text("Vorhanden: ${old.rel}  ·  ${quality(old)}" + if (!newBetter) "  ★" else "", style = MaterialTheme.typography.bodySmall,
                            color = if (!newBetter) ORANGE else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (old != null) OutlinedButton(onClick = { Inbox.replace(item) }) { Text("Neue behalten, alte ersetzen") }
                            OutlinedButton(onClick = { Inbox.keepBoth(item) }) { Text(if (old != null) "Beide behalten" else "Mit neuem Namen übernehmen") }
                            OutlinedButton(onClick = { Inbox.discard(item) }) { Text("Neue verwerfen", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = { TextButton(onClick = { Inbox.dialog = false }) { Text("Später") } },
        dismissButton = {
            TextButton(onClick = { Inbox.openFolder() }) {
                Icon(Icons.Filled.FolderOpen, null, Modifier.size(18.dp)); Text("  Eingang öffnen")
            }
        }
    )
}
