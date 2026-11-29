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
        if (info == null) note = "Das ist kein Kopplungs-Code der Musikplayer-PC-App." else doPair(info)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(
            "Meine Geräte", onBack,
            info = "Höre die Musik von diesem Handy auf deinem PC – wie bei Spotify: Der PC sieht, was hier läuft, kann es steuern, " +
                "und mit „Ausgabe“ wechselst du zwischen Handy und PC. Die Musik bleibt auf dem Handy und wird zum PC gestreamt. " +
                "Dafür brauchst du die Musikplayer-App für Windows (liegt im selben Release wie die APK)."
        )
        SettingRow(
            Icons.Filled.Wifi, "Für meine Geräte erreichbar",
            info = "An: Der PC findet dieses Handy, auch wenn die App geschlossen ist. Android zeigt dafür die Benachrichtigung " +
                "„Für meine Geräte erreichbar“.\n\nAus: Kein gekoppeltes Gerät kann dieses Handy erreichen.",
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
                "In der PC-App auf „Handy koppeln“ klicken, dann den QR-Code scannen. Ohne Kamera: „Code eingeben“ mit Adresse und Code, " +
                    "die unter dem QR-Code stehen.\n\nPC und Handy müssen dafür im selben Netz sein (PC per Kabel und Handy im WLAN am selben Router geht auch)."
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
                // Abgleich mit dem Musikordner am PC (PC-App muss offen sein)
                if (online) TextButton(onClick = { DeviceSync.check(ctx, d) }, enabled = !DeviceSync.checking) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(18.dp)); Text(" Abgleichen")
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
            "Damit das Handy auch nach Stunden noch erreichbar ist: Akku-Optimierung für den Musikplayer ausschalten. " +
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
        // ---------- Unterwegs (Tailscale) ----------
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        TailscaleSection(remember(now) { Devices.myAddresses() })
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
            text = { Text("Der PC hat danach keinen Zugriff mehr auf dieses Handy. Zum erneuten Verbinden einfach wieder koppeln.") },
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
private fun TailscaleSection(addrs: List<String>) {
    val ctx = LocalContext.current.applicationContext
    val ts = addrs.firstOrNull { Devices.isTailscale(it) }
    val installed = remember(addrs) {
        try { ctx.packageManager.getPackageInfo(TAILSCALE_PKG, 0); true } catch (e: Exception) { false }
    }
    DevSection(
        "Unterwegs (Tailscale)",
        "Tailscale verbindet Handy und PC über das Internet, als wären sie im selben Netz. Ohne Tailscale klappt es nur am selben Router.\n\n" +
            "So geht's (einmalig, kostenlos für private Nutzung):\n" +
            "1. Tailscale auf dem Handy und auf dem PC installieren.\n" +
            "2. Auf beiden mit demselben Konto anmelden (z. B. Google) und einschalten.\n" +
            "3. Einmal verbinden, während Tailscale an ist (z. B. noch zu Hause). Dann merkt sich der PC die Tailscale-Adresse – neu koppeln ist nicht nötig.\n\n" +
            "Unterwegs streamt das Handy über mobile Daten: etwa 1 MB pro Minute Musik."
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
        "Adressen dieses Handys: " + addrs.joinToString(", ") { if (Devices.isTailscale(it)) "$it (Tailscale)" else it },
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
    SoundIdStatus()
    DeviceSync.error?.let { Text(it, color = ORANGE, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
    DeviceSync.progress?.let { SyncLine("Aufs Handy", it) }
    DeviceSync.pcProgress?.let { SyncLine("Auf den PC", it) }
    DeviceSync.plan?.let { p -> SyncPlanDialog(p) }
}

/** Vorschau des Abgleichs: neu je Richtung, schon auf beiden (nach Stufe), „vielleicht schon da“, bessere Angaben. */
@Composable
private fun SyncPlanDialog(p: DeviceSync.Plan) {
    val ctx = LocalContext.current.applicationContext
    val r = p.result
    var toPhone by remember(p) { mutableStateOf(r.toPhone.isNotEmpty()) }
    var toPc by remember(p) { mutableStateOf(r.toPc.isNotEmpty()) }
    // „Vielleicht“: nicht angehakt (lieber nachfragen); bessere Angaben: angehakt (Vorschlag)
    val maybe = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>() }
    val better = remember(p) { androidx.compose.runtime.mutableStateListOf<Int>().also { l -> l.addAll(r.better.indices) } }
    val nothing = r.toPhone.isEmpty() && r.toPc.isEmpty() && r.maybe.isEmpty() && r.better.isEmpty()
    AlertDialog(
        onDismissRequest = { DeviceSync.clearPlan() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Abgleich mit ${p.device.name}", Modifier.weight(1f))
                InfoButton("Abgleich", SYNC_INFO)
            }
        },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                r.note?.let { n -> item { Text(n, style = MaterialTheme.typography.labelSmall, color = ORANGE, modifier = Modifier.padding(bottom = 6.dp)) } }
                item { SameLine(r.same) }
                if (nothing) item { Text("Alles gleich – nichts zu kopieren.", Modifier.padding(top = 8.dp)) }
                item { SyncChoice("Vom PC aufs Handy", r.toPhone.size, toPhone) { toPhone = it } }
                item { SyncChoice("Vom Handy auf den PC", r.toPc.size, toPc) { toPc = it } }
                if (r.maybe.isNotEmpty()) {
                    item { SyncHeader(Icons.Filled.HelpOutline, "Vielleicht schon da (${r.maybe.size})", "Ähnlich, aber nicht sicher gleich. Angehakt = trotzdem kopieren. ★ = bessere Angaben.") }
                    items(r.maybe.size) { i ->
                        val m = r.maybe[i]
                        PairRow(
                            checked = i in maybe, onChecked = { if (it) maybe += i else maybe -= i },
                            toPhone = m.toPhone, top = m.src, bottom = m.other, topStar = m.srcBetter, bottomStar = !m.srcBetter && m.src.score != m.other.score,
                            why = m.why
                        )
                    }
                }
                if (r.better.isNotEmpty()) {
                    item { SyncHeader(Icons.Filled.AutoAwesome, "Bessere Angaben (${r.better.size})", "Dasselbe Lied, aber eine Seite hat sauberere Angaben (Interpret, Titel ohne Zusätze, Album). Angehakt = übernehmen: aufs Handy (Interpret, Album, Dateiname) bzw. PC-Datei umbenennen.") }
                    items(r.better.size) { i ->
                        val b = r.better[i]
                        PairRow(
                            checked = i in better, onChecked = { if (it) better += i else better -= i },
                            toPhone = b.onPhone, top = if (b.onPhone) b.pc else b.phone, bottom = if (b.onPhone) b.phone else b.pc,
                            topStar = true, bottomStar = false, why = if (b.onPhone) "PC-Angaben aufs Handy" else "PC-Datei wie am Handy benennen"
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (nothing) TextButton(onClick = { DeviceSync.clearPlan() }) { Text("OK") }
            else TextButton(
                onClick = { DeviceSync.run(ctx, p, DeviceSync.Choice(toPhone, toPc, maybe.toSet(), better.toSet())) },
                enabled = toPhone || toPc || maybe.isNotEmpty() || better.isNotEmpty()
            ) { Text("Ausführen") }
        },
        dismissButton = { if (!nothing) TextButton(onClick = { DeviceSync.clearPlan() }) { Text("Abbrechen") } }
    )
}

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
            InfoButton("Versionen", "Handy und PC sprechen miteinander – das klappt nur sicher mit derselben Version. Bis beide gleich sind, ist am PC die Verbindung gesperrt. „Trotzdem nutzen“ hebt die Sperre für genau diese beiden Versionen auf.")
        }
        Text("Handy $me · PC ${pc.ifEmpty { "älter" }}", style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (phoneOlder) TextButton(onClick = {
                scope.launch { Updater.check(ctx, manual = true); Updater.available?.let { Updater.install(ctx, it) } }
            }) { Icon(Icons.Filled.SystemUpdate, null, Modifier.size(18.dp)); Text(" Handy aktualisieren") }
            else Text("PC aktualisieren: dort Optionen › App-Update", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (phoneOlder) Spacer(Modifier.weight(1f))
            TextButton(onClick = { ask = true }) { Text("Trotzdem nutzen", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Updater.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ORANGE) }
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Trotzdem nutzen?") },
        text = { Text("Mit unterschiedlichen Versionen kann Komisches passieren: falsche Anzeige, Abgleich findet Lieder nicht, Wiedergabe am PC hakt. Besser beide auf dieselbe Version bringen.") },
        confirmButton = { TextButton(onClick = { Store.setVersionOverride(ctx, "$me|$pc"); ask = false; Devices.refreshSeen() }) { Text("Trotzdem nutzen", color = ORANGE) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Abbrechen") } }
    )
}

/**
 * Stand der Klang-IDs, immer sichtbar: „3000 von 3000 ✓“, während der Berechnung mit Balken,
 * fehlgeschlagene Lieder („12 ohne Klang-ID“) mit „Nochmal“.
 */
@Composable
private fun SoundIdStatus() {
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
                    "danach nur noch für neue Lieder.\n\nOhne Klang-ID bleiben Dateien, die das Handy nicht lesen kann – sie werden beim Abgleich nach Name und Länge verglichen."
            )
        }
        if (total > 0 && !ready) androidx.compose.material3.LinearProgressIndicator(
            progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = ORANGE
        )
        if (failed > 0 && !SoundPrints.running) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$failed ohne Klang-ID", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { SoundPrints.retryFailed(ctx) }) { Text("Nochmal versuchen") }
        }
        if (total > 0 && !ready && !SoundPrints.running) TextButton(onClick = { SoundPrints.start(ctx) }) { Text("Jetzt berechnen") }
    }
}

/** Erklärung der vier Stufen (hinter ⓘ). */
internal const val SYNC_INFO =
    "Gelöscht und überschrieben wird nie. Deine Namen und Sortierung am Handy bleiben.\n\n" +
        "Ob ein Lied schon da ist, prüft die App in vier Stufen:\n" +
        "1. Gleiche Datei – dieselben Musikdaten, auch wenn umbenannt oder neu getaggt.\n" +
        "2. Früherer Name – das Handy merkt sich alte Dateinamen beim Umbenennen.\n" +
        "3. Gleicher Klang – der Klang-Fingerabdruck erkennt dasselbe Lied auch in anderer Qualität, anderem Format oder anderer Lautstärke.\n" +
        "4. Name und Länge – wie die Duplikat-Suche.\n\n" +
        "Nur bei „Vielleicht schon da“ entscheidest du (nicht angehakt). Hat eine Seite deutlich bessere Angaben, wird vorgeschlagen, sie zu übernehmen.\n\n" +
        "Neue Lieder vom PC kommen nach Music/<Interpret>/<Album>, neue vom Handy in den Musikordner am PC."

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

@Composable
private fun SyncHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, info: String) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = ORANGE)
        Text("  $title", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        InfoButton(title, info)
    }
}

/** Zwei Lieder untereinander (oben das, was kopiert bzw. übernommen würde), Richtung als Symbol, ★ = bessere Angaben. */
@Composable
private fun PairRow(
    checked: Boolean, onChecked: (Boolean) -> Unit, toPhone: Boolean,
    top: SyncMatch.Side, bottom: SyncMatch.Side, topStar: Boolean, bottomStar: Boolean, why: String
) {
    Row(Modifier.fillMaxWidth().clickable { onChecked(!checked) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChecked)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (toPhone) Icons.Filled.Computer else Icons.Filled.Smartphone, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" " + (if (topStar) "★ " else "") + line(top), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (toPhone) Icons.Filled.Smartphone else Icons.Filled.Computer, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" " + (if (bottomStar) "★ " else "") + line(bottom), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(why, style = MaterialTheme.typography.labelSmall, color = ORANGE)
        }
    }
}

private fun line(s: SyncMatch.Side) = if (s.artist.isBlank()) s.title else "${s.title} · ${s.artist}"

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
