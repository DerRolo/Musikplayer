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
        PageHeader("Meine Geräte", onBack)
        Text(
            "Höre die Musik von diesem Handy auf deinem PC – wie bei Spotify: Der PC sieht, was hier läuft, kann es steuern, " +
                "und mit „Ausgabe“ wechselst du zwischen Handy und PC. Die Musik bleibt auf dem Handy und wird zum PC gestreamt. " +
                "Dafür brauchst du die Musikplayer-App für Windows.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Für meine Geräte erreichbar", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (reachable) "An – auch wenn die App geschlossen ist (Benachrichtigung „Für meine Geräte erreichbar“)."
                    else "Aus – der PC findet dieses Handy nicht.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = reachable, onCheckedChange = { setReachable(it) })
        }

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
        }
        Text(
            "In der PC-App auf „Handy koppeln“ klicken, dann den QR-Code scannen. PC und Handy müssen dafür im selben Netz sein " +
                "(PC per Kabel und Handy im WLAN am selben Router geht auch).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        if (busy) CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp))
        note?.let { Text(it, color = ORANGE, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }

        // ---------- Gekoppelte Geräte ----------
        Text(
            "Gekoppelte Geräte", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
        )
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
                            reachable -> "Nicht verbunden (PC-App zu oder anderes Netz)"
                            else -> "Nicht erreichbar – Schalter oben ist aus"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (online) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { remove = d }) { Icon(Icons.Filled.Delete, "Entkoppeln") }
            }
        }

        // ---------- Akku ----------
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(
            "Damit das Handy auch nach Stunden noch erreichbar ist: Akku-Optimierung für den Musikplayer ausschalten. " +
                "Auf Xiaomi zusätzlich in den App-Einstellungen „Autostart“ erlauben und Energiesparen auf „Keine Einschränkungen“.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    Text(
        "Unterwegs (Tailscale)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
    )
    Text(
        when {
            ts != null -> "Tailscale ist an ($ts). Dein PC erreicht dieses Handy auch, wenn ihr nicht im selben Netz seid."
            installed -> "Tailscale ist installiert, aber gerade aus. Für unterwegs in der Tailscale-App einschalten."
            else -> "Nicht eingerichtet. Ohne Tailscale klappt es nur, wenn PC und Handy am selben Router hängen."
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (ts != null) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    Text(
        "So geht's (einmalig, kostenlos für private Nutzung):\n" +
            "1. Tailscale auf dem Handy und auf dem PC installieren.\n" +
            "2. Auf beiden mit demselben Konto anmelden (z. B. Google) und einschalten.\n" +
            "3. Einmal verbinden, während Tailscale an ist (z. B. noch zu Hause). Dann merkt sich der PC die Tailscale-Adresse – neu koppeln ist nicht nötig.\n" +
            "Unterwegs streamt das Handy über mobile Daten: etwa 1 MB pro Minute Musik.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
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
