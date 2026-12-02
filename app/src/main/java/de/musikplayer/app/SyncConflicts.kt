package de.musikplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Wurde dieselbe Datei auf beiden Seiten geändert, behält Syncthing eine Version und legt die andere daneben
 * („Name.sync-conflict-DATUM-ZEIT-ID.mp3“). Hier sieht man beide mit Datum und Größe und entscheidet selbst.
 */
object SyncConflicts {
    class Item(val orig: File, val other: File)

    private val mark = Regex("\\.sync-conflict-\\d{8}-\\d{6}-[A-Za-z0-9]+")

    /** Blockierend (Ordner durchsuchen) – nicht im Hauptthread. */
    fun find(): List<Item> {
        val out = ArrayList<Item>()
        try {
            val root = PlaylistFiles.root()
            root.walkTopDown().onEnter { d -> d == root || !d.name.startsWith(".") }
                .filter { it.isFile && mark.containsMatchIn(it.name) }
                .forEach { out += Item(File(it.parentFile, it.name.replace(mark, "")), it) }
        } catch (e: Exception) { }
        return out.sortedBy { it.orig.name.lowercase() }
    }

    fun keepOriginal(i: Item) = i.other.delete()

    fun takeOther(i: Item): Boolean {
        if (i.orig.exists() && !i.orig.delete()) return false
        return i.other.renameTo(i.orig)
    }

    fun keepBoth(i: Item): Boolean {
        val base = i.orig.nameWithoutExtension; val ext = i.orig.extension.let { if (it.isEmpty()) "" else ".$it" }
        var n = 0
        var f: File
        do { f = File(i.orig.parentFile, "$base (Konflikt${if (n == 0) "" else " $n"})$ext"); n++ } while (f.exists())
        return i.other.renameTo(f)
    }
}

/** Hinweis oben in der App: „Synchronisation verfügbar“ – nach links/rechts wegwischen oder „Jetzt“. */
@Composable
fun SyncAvailBanner() {
    val prog = SyncActivity.progressText()
    if (SyncActivity.askFromPc) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(ORANGE.copy(alpha = 0.18f)).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Sync, null, Modifier.size(20.dp), tint = ORANGE)
            Text("Der PC möchte synchronisieren", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { SyncActivity.answerPc(false) }) { Text("Ablehnen") }
            TextButton(onClick = { SyncActivity.answerPc(true) }) { Text("Annehmen", color = ORANGE) }
        }
        return
    }
    val res = SyncActivity.result
    var shown by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(res) {
        if (res != null) { shown = res; kotlinx.coroutines.delay(10_000); if (shown == res) shown = null } else shown = null
    }
    if (!SyncActivity.available && SyncActivity.step == null && prog == null) {
        shown?.let { t ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp)) {
                val ok = t.startsWith("Synchronisation erfolgreich")
                val bctx = androidx.compose.ui.platform.LocalContext.current
                Text(t, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (ok) androidx.compose.ui.graphics.Color(0xFF66BB6A) else MaterialTheme.colorScheme.onSurface)
                // Bei Fehlern gleich das Protokoll anbieten
                if (!ok) TextButton(onClick = { Devices.onMessage?.invoke(ProtocolExport.save(bctx)) }) { Text("Protokoll", color = ORANGE) }
            }
        }
        return
    }
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var dx by remember { mutableStateOf(0f) }
    Row(
        Modifier.offset { IntOffset(dx.roundToInt(), 0) }
            .fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(ORANGE.copy(alpha = 0.18f))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (kotlin.math.abs(dx) > 160f) SyncActivity.dismissAvail(ctx); dx = 0f },
                    onDragCancel = { dx = 0f }
                ) { _, d -> dx += d }
            }
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Sync, null, Modifier.size(20.dp), tint = ORANGE)
        val running = SyncActivity.step
        Text(
            when {
                running != null -> running + (prog?.let { "\n$it" } ?: "")
                prog != null -> "Synchronisation läuft\n$prog"
                else -> "Synchronisation verfügbar"
            }, Modifier.weight(1f).padding(start = 10.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface
        )
        if (running == null && prog == null) TextButton(onClick = { scope.launch { SyncActivity.syncNow() } }) { Text("Jetzt", color = ORANGE) }
    }
}

/** Schalter „Automatisch synchronisieren“ (neben Schnell-Sync); die Erklärung steckt hinter dem ⓘ. */
@Composable
fun AutoSyncRow() {
    val ctx = LocalContext.current.applicationContext
    var on by remember { mutableStateOf(Store.autoSync) }
    SettingRow(Icons.Filled.Sync, "Automatisch synchronisieren", onClick = { on = !on; SyncActivity.setAuto(ctx, on) }) {
        InfoButton(
            "Automatisch synchronisieren",
            "An (Standard): Syncthing läuft ständig und gleicht von selbst ab, sobald PC und Handy da sind.\n\n" +
                "Aus: Syncthing ruht und braucht keine Akkuleistung. Ändert sich hier oder am PC etwas, erscheint „Synchronisation verfügbar“ " +
                "(wegwischbar, auch als Benachrichtigung). Mit „Jetzt synchronisieren“ wird einmal abgeglichen, danach ruht es wieder – der PC wird dabei mit geweckt.\n\n" +
                "Der Schalter gilt pro Gerät; am PC gibt es denselben unter Abgleich."
        )
        Switch(on, { on = it; SyncActivity.setAuto(ctx, it) })
    }
}

/** Kopplung mit dem PC, jetzt hier unter Abgleich & Sync: wer ist gekoppelt, erreichbar?, Koppeln/Verwalten. */
@Composable
fun PairingSection(onOpen: () -> Unit) {
    Devices.seenTick
    val list = Store.pairedDevices
    SettingRow(
        Icons.Filled.Computer, "Kopplung",
        sub = if (list.isEmpty()) "Noch kein PC gekoppelt" else list.joinToString { it.name + if (Devices.isOnline(it.id)) " · erreichbar" else " · nicht erreichbar" },
        onClick = onOpen
    ) { Text(if (list.isEmpty()) "Koppeln" else "Verwalten", color = ORANGE, style = MaterialTheme.typography.labelLarge) }
}

/** Unterschiedliche Versionen derselben Datei (Syncthing-Konflikte): beide ansehen, eine wählen. Ohne Konflikte unsichtbar. */
@Composable
fun SyncConflictSection() {
    var items by remember { mutableStateOf<List<SyncConflicts.Item>>(emptyList()) }
    var tick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tick, SyncActivity.lastOk) { items = withContext(Dispatchers.IO) { SyncConflicts.find() } }
    if (items.isEmpty()) return
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY) }
    fun side(f: File) = if (f.exists()) "${fmt.format(java.util.Date(f.lastModified()))} · ${"%.1f".format(f.length() / 1048576.0)} MB" else "fehlt"
    fun act(block: () -> Unit) { scope.launch { withContext(Dispatchers.IO) { block() }; SyncActivity.onIndex?.invoke(); tick++ } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Unterschiedliche Versionen (${items.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            InfoButton("Unterschiedliche Versionen", "Diese Dateien wurden auf Handy und PC gleichzeitig geändert, während sie nicht verbunden waren. Syncthing hat eine Version behalten und die andere daneben gelegt. Du entscheidest, welche gilt – oder behältst beide.")
        }
        for (i in items.take(30)) Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(10.dp)
        ) {
            Text(i.orig.name, style = MaterialTheme.typography.bodyMedium)
            Text("Im Ordner: " + side(i.orig), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Andere Version: " + side(i.other), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                TextButton(onClick = { act { SyncConflicts.keepOriginal(i) } }) { Text("Aktuelle", color = ORANGE) }
                TextButton(onClick = { act { SyncConflicts.takeOther(i) } }) { Text("Andere nehmen", color = ORANGE) }
                TextButton(onClick = { act { SyncConflicts.keepBoth(i) } }) { Text("Beide", color = ORANGE) }
            }
        }
    }
}
