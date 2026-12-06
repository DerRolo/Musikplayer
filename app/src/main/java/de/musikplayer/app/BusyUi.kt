package de.musikplayer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Sperrt die Bedienung, solange eine lange Arbeit läuft (z. B. viele Namen übernehmen),
 * und zeigt, was gerade passiert – mit Zähler und Balken, wenn die Menge bekannt ist.
 * Zurück und Tippen daneben schließen nichts: abbrechen mitten im Umbenennen wäre gefährlich.
 */
@Composable
fun BusyDialog(b: MusicViewModel.Busy) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = RoundedCornerShape(20.dp), tonalElevation = 6.dp, modifier = Modifier.widthIn(min = 260.dp, max = 420.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(b.title, style = MaterialTheme.typography.titleMedium)
                if (b.total > 0) {
                    LinearProgressIndicator(
                        progress = { (b.done.toFloat() / b.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(), color = ORANGE
                    )
                    Text("${b.done} / ${b.total}", style = MaterialTheme.typography.labelLarge, color = ORANGE)
                } else {
                    CircularProgressIndicator(color = ORANGE)
                }
                Text(b.step, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Bitte die App geöffnet lassen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
