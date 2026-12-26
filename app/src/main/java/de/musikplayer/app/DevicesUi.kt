package de.musikplayer.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optionen → Meine Geräte: PC koppeln, gekoppelte Geräte, „Für meine Geräte erreichbar“. */
@Composable
fun DevicesPage(onBack: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var reachable by remember { mutableStateOf(Store.devReachable) }
    var devices by remember { mutableStateOf(Store.pairedDevices) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<PairedDevice?>(null) }
    // Status regelmäßig auffrischen (verbunden / nicht verbunden)
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(3000); now = System.currentTimeMillis() } }
    @Suppress("UNUSED_VARIABLE") val tick = Devices.seenTick

    fun setReachable(on: Boolean) {
        reachable = on
        Store.setDevReachable(ctx, on)
        if (on) DeviceService.start(ctx) else DeviceService.stop(ctx)
    }

    fun doPair(info: Devices.PairInfo) {
        if (!reachable) setReachable(true)
        busy = true; note = "Verbinde mit dem PC …"
        scope.launch {
            // dem Dienst einen Moment zum Starten geben, damit der Port feststeht
            delay(400)
            val r = withContext(Dispatchers.IO) { Devices.pair(ctx, info) }
            busy = false
            note = when (r) {
                is Devices.PairResult.Ok -> "Gekoppelt mit ${r.name}. Am PC siehst du jetzt, was hier läuft."
                is Devices.PairResult.Fail -> r.msg
            }
            devices = Store.pairedDevices
        }
    }

    val scan = rememberLauncherForActivityResult(ScanContract()) { res ->
        val text = res.contents ?: return@rememberLauncherForActivityResult
        val info = Devices.parsePair(text)
        if (info == null) note = "Das ist kein Kopplungs-Code der Rolofy-PC-App." else doPair(info)
    }

    ScrollPage(Modifier.fillMaxSize()) {
        PageHeader(
            "Meine Geräte", onBack,
            info = "Höre die Musik von diesem Smartphone auf deinem PC – wie bei Spotify: Der PC sieht, was hier läuft, kann es steuern, " +
                "und mit „Ausgabe“ wechselst du zwischen Smartphone und PC. Die Musik bleibt auf dem Smartphone und wird zum PC gestreamt. " +
                "Dafür brauchst du die Rolofy-App für Windows (liegt im selben Release wie die APK)."
        )
        SettingRow(
            Icons.Filled.Wifi, "Für meine Geräte erreichbar",
            info = "An: Der PC findet dieses Smartphone, auch wenn die App geschlossen ist. Android zeigt dafür die Benachrichtigung " +
                "„Für meine Geräte erreichbar“.\n\nAus: Kein gekoppeltes Gerät kann dieses Smartphone erreichen.",
            onClick = { setReachable(!reachable) }
        ) { Switch(checked = reachable, onCheckedChange = { setReachable(it) }) }

        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scan.launch(
                        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("QR-Code in der PC-App scannen")
                            .setBeepEnabled(false).setOrientationLocked(true)
                    )
                },
                enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = ORANGE)
            ) { Icon(Icons.Filled.QrCodeScanner, null, Modifier.size(18.dp)); Text("  PC koppeln") }
            OutlinedButton(onClick = { manual = true }, enabled = !busy) { Text("Code eingeben") }
            InfoButton(
                "PC koppeln",
                "In der PC-App auf „Smartphone koppeln“ klicken, dann den QR-Code scannen. Ohne Kamera: „Code eingeben“ mit Adresse und Code, " +
                    "die unter dem QR-Code stehen.\n\nPC und Smartphone müssen dafür im selben Netz sein (PC per Kabel und Smartphone im WLAN am selben Router geht auch)."
            )
        }
        if (busy) CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp))
        note?.let { Text(it, color = ORANGE, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }

        // ---------- Gekoppelte Geräte ----------
        DevSection("Gekoppelte Geräte")
        if (devices.isEmpty()) Text(
            "Noch keins.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        for (d in devices) {
            val online = now > 0 && Devices.isOnline(d.id)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Computer, null, tint = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            Devices.outTarget == d.id -> "Musik läuft gerade dort"
                            online -> "Verbunden"
                            reachable -> "Nicht verbunden"
                            else -> "Nicht erreichbar – Schalter oben ist aus"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (online) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Abgleich mit dem Musikordner am PC (PC-App muss offen sein) – mit Syncthing nicht nötig
                if (online && Store.syncMode == 0) TextButton(onClick = { DeviceSync.check(ctx, d) }, enabled = !DeviceSync.checking) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(18.dp)); Text(" Abgleichen")
                }
                if (Store.syncMode == 1) TextButton(
                    onClick = { scope.launch { SyncActivity.syncNow() } },
                    enabled = online && SyncActivity.step == null && SyncActivity.syncBlock() == null
                ) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(18.dp)); Text(if (SyncActivity.step != null) " Läuft …" else " Sync")
                }
                IconButton(onClick = { remove = d }) { Icon(Icons.Filled.Delete, "Entkoppeln") }
            }
            @Suppress("UNUSED_VARIABLE") val seen = Devices.seenTick
            if (online) Devices.mismatch(ctx, d.id)?.let { (me, pc) -> VersionWarning(me, pc) }
        }
        SyncStatus()

        // ---------- Akku ----------
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        DevSection(
            "Akku",
            "Damit das Smartphone auch nach Stunden noch erreichbar ist: Akku-Optimierung für den Musikplayer ausschalten. " +
                "Auf Xiaomi zusätzlich in den App-Einstellungen „Autostart“ erlauben und Energiesparen auf „Keine Einschränkungen“."
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val i = if (Build.VERSION.SDK_INT >= 23)
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }) { Text("Akku-Optimierung aus") }
            OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("App-Einstellungen") }
        }
        // Tailscale und Klang-IDs stehen jetzt unter Optionen › Abgleich & Sync
    }

    if (manual) {
        var host by remember { mutableStateOf("") }
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { manual = false },
            title = { Text("Code eingeben") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Die PC-App zeigt unter dem QR-Code eine Adresse und einen Code.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(host, { host = it.trim() }, label = { Text("Adresse, z. B. 192.168.178.20") }, singleLine = true)
                    OutlinedTextField(code, { code = it.trim().uppercase() }, label = { Text("Code") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    manual = false
                    val h = host.substringBefore(':')
                    val p = host.substringAfter(':', "").toIntOrNull() ?: Devices.PC_PORT
                    doPair(Devices.PairInfo(listOf(h), p, code))
                }, enabled = host.isNotBlank() && code.isNotBlank()) { Text("Koppeln") }
            },
            dismissButton = { TextButton(onClick = { manual = false }) { Text("Abbrechen") } }
        )
    }

    remove?.let { d ->
        AlertDialog(
            onDismissRequest = { remove = null },
            title = { Text("${d.name} entkoppeln?") },
            text = { Text("Der PC hat danach keinen Zugriff mehr auf dieses Smartphone. Zum erneuten Verbinden einfach wieder koppeln.") },
            confirmButton = { TextButton(onClick = { Devices.unpair(ctx, d.id); devices = Store.pairedDevices; remove = null }) { Text("Entkoppeln") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Abbrechen") } }
        )
    }
}

private const val TAILSCALE_PKG = "com.tailscale.ipn"

/**
 * Unterwegs hören: Tailscale verbindet Handy und PC über das Internet, als wären sie im selben Netz.
 * Die App braucht dafür nichts Besonderes – beim Koppeln und bei jeder Abfrage kennt der PC auch die Tailscale-Adresse.
 */
@Composable
internal fun TailscaleSection(addrs: List<String>) {
    val ctx = LocalContext.current.applicationContext
    val ts = addrs.firstOrNull { Devices.isTailscale(it) }
    val installed = remember(addrs) {
        try { ctx.packageManager.getPackageInfo(TAILSCALE_PKG, 0); true } catch (e: Exception) { false }
    }
    DevSection(
        "Unterwegs (Tailscale)",
        "Tailscale verbindet Smartphone und PC über das Internet, als wären sie im selben Netz. Ohne Tailscale klappt es nur am selben Router.\n\n" +
            "So geht's (einmalig, kostenlos für private Nutzung):\n" +
            "1. Tailscale auf dem Smartphone und auf dem PC installieren.\n" +
            "2. Auf beiden mit demselben Konto anmelden (z. B. Google) und einschalten.\n" +
            "3. Einmal verbinden, während Tailscale an ist (z. B. noch zu Hause). Dann merkt sich der PC die Tailscale-Adresse – neu koppeln ist nicht nötig.\n\n" +
            "Unterwegs streamt das Smartphone über mobile Daten: etwa 1 MB pro Minute Musik."
    )
    Text(
        when {
            ts != null -> "An · $ts"
            installed -> "Installiert, aber aus"
            else -> "Nicht eingerichtet"
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (ts != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (installed) OutlinedButton(onClick = {
            ctx.packageManager.getLaunchIntentForPackage(TAILSCALE_PKG)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("Tailscale öffnen") }
        else OutlinedButton(onClick = {
            val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$TAILSCALE_PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(market) } catch (e: Exception) {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$TAILSCALE_PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }) { Text("Tailscale installieren") }
    }
    if (addrs.isNotEmpty()) Text(
        "Adressen dieses Smartphones: " + addrs.joinToString(", ") { if (Devices.isTailscale(it)) "$it (Tailscale)" else it },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** Abschnittstitel auf „Meine Geräte“, optional mit ⓘ. */
@Composable
private fun DevSection(title: String, info: String? = null) {
    Row(Modifier.padding(start = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        if (info != null) InfoButton(title, info)
    }
}

/** Abgleich mit dem PC: Prüfen läuft, Vorschau zum Bestätigen, Fortschritt in beide Richtungen. */
@Composable
private fun SyncStatus() {
    val ctx = LocalContext.current.applicationContext
    if (DeviceSync.checking) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp)); Text("  Vergleiche mit dem PC …", style = MaterialTheme.typography.bodySmall)
    }
    DeviceSync.error?.let { Text(it, color = ORANGE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
    DeviceSync.progress?.let { SyncLine("Aufs Smartphone", it) }
    DeviceSync.pcProgress?.let { SyncLine("Auf den PC", it) }
    if (DeviceSync.progress?.finished == false || DeviceSync.pcProgress?.finished == false)
        TextButton(onClick = { DeviceSync.stop() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Abbrechen") }
    DeviceSync.plan?.let { p -> SyncPlanDialog(p) }
}

/**
 * Vorschau des Abgleichs – übersichtlich in Reitern: Aufs Handy · Auf den PC · Vielleicht · Bessere Angaben.
 * Je Reiter Filter, „Alle“/„Keine“, Häkchen je Lied, Länge und „ausblenden“ (nicht mehr vorschlagen).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SyncPlanDialog(p: DeviceSync.Plan) {
    val ctx = LocalContext.current.applicationContext
    val r = p.result
    // Auswahl je Reiter (Positionen): neu = alle, Vielleicht = keine, bessere Angaben = alle
    val selPhone = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(r.toPhone.indices) } }
    val selPc = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(r.toPc.indices) } }
    val selMaybe = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val selBetter = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>().also { it.addAll(r.better.indices) } }
    val hidden = remember(p) { androidx.compose.runtime.mutableStateListOf<String>() }
    val tabs = listOf("Aufs Smartphone" to r.toPhone.size, "Auf den PC" to r.toPc.size, "Vielleicht" to r.maybe.size, "Bessere Angaben" to r.better.size)
    var tab by remember(p) { mutableStateOf(tabs.indexOfFirst { it.second > 0 }.coerceAtLeast(0)) }
    var filter by remember(p) { mutableStateOf("") }
    val nothing = tabs.all { it.second == 0 }

    // Zeilen des aktuellen Reiters: (Position, oben, unten oder null, Grund, Ausblende-Schlüssel)
    data class Row5(val i: Int, val top: SyncMatch.Side, val bottom: SyncMatch.Side?, val why: String, val key: String, val toPhone: Boolean)
    val rows: List<Row5> = when (tab) {
        0 -> r.toPhone.mapIndexed { i, s -> Row5(i, s, null, "", s.ignoreKey("pc"), true) }
        1 -> r.toPc.mapIndexed { i, s -> Row5(i, s, null, "", s.ignoreKey("ph"), false) }
        2 -> r.maybe.mapIndexed { i, m -> Row5(i, m.src, m.other, m.why + if (m.srcBetter) " · ★ bessere Angaben" else "", m.ignoreKey, m.toPhone) }
        else -> r.better.mapIndexed { i, b -> Row5(i, if (b.onPhone) b.pc else b.phone, if (b.onPhone) b.phone else b.pc, if (b.onPhone) "PC-Angaben aufs Smartphone" else "Dateiname vom Smartphone übernehmen", b.ignoreKey, b.onPhone) }
    }
    val sel = when (tab) { 0 -> selPhone; 1 -> selPc; 2 -> selMaybe; else -> selBetter }
    val q = Names.fold(filter.trim())
    val shown = rows.filter { it.key !in hidden && (q.isEmpty() || q in Names.fold(it.top.title + " " + it.top.artist + " " + (it.bottom?.title ?: ""))) }

    AlertDialog(
        onDismissRequest = { DeviceSync.clearPlan() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Abgleich mit ${p.device.name}", Modifier.weight(1f))
                InfoButton("Abgleich", SYNC_INFO)
            }
        },
        text = {
            Column {
                r.note?.let { n -> Text(n, style = MaterialTheme.typography.labelSmall, color = ORANGE, modifier = Modifier.padding(bottom = 4.dp)) }
                SameLine(r.same)
                if (r.ignored > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${r.ignored} ausgeblendet", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { Store.clearSyncIgnore(ctx); DeviceSync.check(ctx, p.device) }) { Text("wieder zeigen") }
                }
                if (nothing) { Text("Alles gleich – nichts zu kopieren.", Modifier.padding(top = 8.dp)); return@Column }
                // Reiter
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tabs.forEachIndexed { i, (label, n) ->
                        androidx.compose.material3.FilterChip(selected = tab == i, onClick = { tab = i; filter = "" }, label = { Text("$label $n") }, enabled = n > 0)
                    }
                }
                // Filter + Alle/Keine
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(filter, { filter = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Filtern") })
                    TextButton(onClick = { shown.forEach { if (it.i !in sel) sel += it.i } }) { Text("Alle") }
                    TextButton(onClick = { sel.removeAll(shown.map { it.i }.toSet()) }) { Text("Keine") }
                }
                Text("${shown.count { it.i in sel }} von ${shown.size} gewählt", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown.size) { k ->
                        val row = shown[k]
                        val on = row.i in sel
                        Row(Modifier.fillMaxWidth().clickable { if (on) sel -= row.i else sel += row.i }, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = on, onCheckedChange = { if (it) sel += row.i else sel -= row.i })
                            Column(Modifier.weight(1f)) {
                                Text(line(row.top), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                row.bottom?.let { b ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(if (row.toPhone) Icons.Filled.Smartphone else Icons.Filled.Computer, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(" " + line(b), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (row.why.isNotEmpty()) Text(row.why, style = MaterialTheme.typography.labelSmall, color = ORANGE)
                            }
                            Text(formatDuration(row.top.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            // ausblenden = künftig nicht mehr vorschlagen
                            IconButton(onClick = { hidden += row.key; sel -= row.i }) { Icon(Icons.Filled.VisibilityOff, "Nicht mehr vorschlagen", Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (nothing) TextButton(onClick = { DeviceSync.clearPlan() }) { Text("OK") }
            else TextButton(onClick = {
                DeviceSync.run(ctx, p, DeviceSync.Choice(selPhone.toSet(), selPc.toSet(), selMaybe.toSet(), selBetter.toSet(), hidden.toSet()))
            }, enabled = selPhone.isNotEmpty() || selPc.isNotEmpty() || selMaybe.isNotEmpty() || selBetter.isNotEmpty() || hidden.isNotEmpty()) {
                Text("Ausführen")
            }
        },
        dismissButton = { if (!nothing) TextButton(onClick = { DeviceSync.clearPlan() }) { Text("Abbrechen") } }
    )
}

/** Erklärung der vier Stufen (hinter ⓘ). */
internal const val SYNC_INFO =
    "Gelöscht und überschrieben wird nie. Deine Namen und Sortierung bleiben.\n\n" +
        "Ob ein Lied schon da ist, prüft die App in vier Stufen:\n" +
        "1. Gleiche Datei – dieselben Musikdaten, auch wenn umbenannt oder neu getaggt.\n" +
        "2. Früherer Name – das Smartphone merkt sich alte Dateinamen beim Umbenennen.\n" +
        "3. Gleicher Klang – der Klang-Fingerabdruck erkennt dasselbe Lied auch in anderer Qualität, anderem Format oder anderer Lautstärke.\n" +
        "4. Name und Länge – wie die Duplikat-Suche.\n\n" +
        "Reiter: Aufs Smartphone / Auf den PC = neue Lieder (angehakt). Vielleicht = ähnlich, aber nicht sicher gleich (nicht angehakt, angehakt = trotzdem kopieren). " +
        "Bessere Angaben = dasselbe Lied, eine Seite ist sauberer benannt (angehakt = übernehmen).\n\n" +
        "Auge = nicht mehr vorschlagen (auch bei späteren Abgleichen). „wieder zeigen“ holt sie zurück."

@Composable
private fun SameLine(same: Map<String, Int>) {
    val total = same.values.sum()
    Column(Modifier.padding(bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = Color(0xFF66BB6A))
            Text("  Schon auf beiden: $total", style = MaterialTheme.typography.titleSmall)
        }
        if (same.isNotEmpty()) Text(
            same.entries.joinToString(" · ") { "${it.key} ${it.value}" },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 24.dp)
        )
    }
}

private fun line(s: SyncMatch.Side) = if (s.artist.isBlank()) s.title else "${s.title} · ${s.artist}"

/**
 * Handy und PC haben unterschiedliche Versionen: Hinweis mit „aktualisieren“ (wer älter ist) und „Trotzdem nutzen“
 * (mit Warnung, gilt nur für genau dieses Versionspaar). Der PC sperrt in dem Fall Wiedergabe und Abgleich.
 */
@Composable
private fun VersionWarning(me: String, pc: String) {
    val ctx = LocalContext.current.applicationContext
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    val phoneOlder = Devices.older(me, pc)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .background(ORANGE.copy(alpha = 0.12f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, null, tint = ORANGE)
            Text("  Versionen unterschiedlich", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            InfoButton("Versionen", "Smartphone und PC sprechen miteinander – das klappt nur sicher mit derselben Version. Bis beide gleich sind, ist am PC die Verbindung gesperrt. „Trotzdem nutzen“ hebt die Sperre für genau diese beiden Versionen auf.")
        }
        Text("Smartphone $me · PC ${pc.ifEmpty { "älter" }}", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (phoneOlder) TextButton(onClick = {
                scope.launch { Updater.check(ctx, manual = true); Updater.available?.let { Updater.ask(it) } }
            }) { Icon(Icons.Filled.SystemUpdate, null, Modifier.size(18.dp)); Text(" Smartphone aktualisieren") }
            else Text("PC aktualisieren: dort Optionen › App-Update", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (phoneOlder) Spacer(Modifier.weight(1f))
            TextButton(onClick = { ask = true }) { Text("Trotzdem nutzen", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Updater.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Trotzdem nutzen?") },
        text = { Text("Mit unterschiedlichen Versionen kann Komisches passieren: falsche Anzeige, Abgleich findet Lieder nicht, Wiedergabe hakt. Besser beide auf dieselbe Version bringen.") },
        confirmButton = { TextButton(onClick = { Store.setVersionOverride(ctx, "$me|$pc"); ask = false; Devices.refreshSeen() }) { Text("Trotzdem nutzen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Abbrechen") } }
    )
}

/**
 * Stand der Klang-IDs, immer sichtbar: „3000 von 3000 ✓“, während der Berechnung mit Balken,
 * fehlgeschlagene Lieder („12 ohne Klang-ID“) mit „Nochmal“.
 */
@Composable
internal fun SoundIdStatus() {
    val ctx = LocalContext.current.applicationContext
    // beim Öffnen und nach jedem Zwischenstand neu zählen
    LaunchedEffect(SoundPrints.tick) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { SoundPrints.count(ctx) } }
    val total = SoundPrints.total
    val done = SoundPrints.done
    val failed = SoundPrints.failed
    val ready = total >= 0 && done >= total
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.GraphicEq, null, Modifier.size(20.dp), tint = if (ready) Color(0xFF66BB6A) else ORANGE)
            Text("  Klang-IDs", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(
                when {
                    total < 0 -> "…"
                    ready -> "${total - failed} von $total ✓"
                    else -> "$done von $total"
                },
                style = MaterialTheme.typography.bodyMedium, color = if (ready) Color(0xFF66BB6A) else ORANGE
            )
            InfoButton(
                "Klang-IDs",
                "Jedes Lied bekommt einmal eine Klang-ID (Ton-Schlüssel und Klang-Fingerabdruck). Damit erkennt der Abgleich mit dem PC " +
                    "und das Übernehmen im Jam dasselbe Lied, egal wie es heißt. Berechnet wird im Hintergrund, etwa eine halbe Sekunde je Lied; " +
                    "danach nur noch für neue Lieder.\n\nOhne Klang-ID bleiben Dateien, die das Smartphone nicht lesen kann – sie werden beim Abgleich nach Name und Länge verglichen."
            )
        }
        if (total > 0 && !ready) androidx.compose.material3.LinearProgressIndicator(
            progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = ORANGE
        )
        var openFailed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        if (failed > 0 && !SoundPrints.running) {
            Row(Modifier.fillMaxWidth().clickable { openFailed = !openFailed }, verticalAlignment = Alignment.CenterVertically) {
                Text((if (openFailed) "▾ " else "▸ ") + "$failed ohne Klang-ID – welche?", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { SoundPrints.retryFailed(ctx) }) { Text("Nochmal versuchen") }
            }
            if (openFailed) {
                val list = androidx.compose.runtime.remember(failed) { SoundPrints.failedTracks() }
                ScrollColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                    items(list, key = { it.path }) { t ->
                        Text("${t.title.ifBlank { t.fileName }} · ${t.artist.ifBlank { "?" }}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (total > 0 && !ready && !SoundPrints.running) TextButton(onClick = { SoundPrints.start(ctx) }) { Text("Jetzt berechnen") }
    }
}


@Composable
private fun SyncChoice(label: String, count: Int, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = count > 0) { onChecked(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChecked, enabled = count > 0)
        Text("$label: $count " + if (count == 1) "Lied" else "Lieder")
    }
}

@Composable
private fun SyncLine(label: String, p: DeviceSync.Progress) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            if (p.finished) "$label: fertig – ${p.done} kopiert" + (if (p.failed > 0) ", ${p.failed} fehlgeschlagen" else "")
            else "$label: ${p.done} von ${p.total} · ${p.current}",
            style = MaterialTheme.typography.bodySmall, maxLines = 1
        )
        androidx.compose.material3.LinearProgressIndicator(
            progress = { if (p.total == 0) 1f else (p.done + p.failed).toFloat() / p.total }, modifier = Modifier.fillMaxWidth()
        )
    }
}
