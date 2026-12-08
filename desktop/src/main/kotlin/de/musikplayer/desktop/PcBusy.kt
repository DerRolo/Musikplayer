package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Längere Arbeiten im Aufräumen (Umbenennen, Einsortieren, Kombi-Ordner): großer Balken in der Mitte, Bedienung gesperrt,
 * bis die Arbeit fertig UND der Musikordner neu eingelesen ist – so sieht nichts „hängend“ aus und nichts wird doppelt gestartet.
 */
object PcBusy {
    class State(val title: String, val step: String, val done: Int, val total: Int)

    var state by mutableStateOf<State?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Startet [work] (im Hauptfaden, mit Pausen für die Anzeige). Läuft schon etwas, passiert nichts. */
    fun run(title: String, work: suspend (progress: (String, Int, Int) -> Unit) -> Unit) {
        if (state != null) return
        state = State(title, "Wird vorbereitet …", 0, 0)
        scope.launch {
            try { work { step, d, n -> state = State(title, step, d, n) } }
            catch (e: Exception) { AppLog.e("Aufräumen", "$title fehlgeschlagen", e); PhoneLink.message = "$title ging nicht: ${e.message}" }
            finally { state = null }
        }
    }
}

/** Abdeckung mit großem Fortschrittsbalken; fängt alle Klicks ab, solange gearbeitet wird. */
@Composable
fun PcBusyOverlay() {
    val s = PcBusy.state ?: return
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { },
        contentAlignment = Alignment.Center
    ) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(Modifier.width(480.dp).padding(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.title, style = MaterialTheme.typography.titleLarge)
                Text(s.step, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.total > 0) {
                    LinearProgressIndicator(progress = { (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = ORANGE)
                    Text("${s.done.coerceAtMost(s.total)} von ${s.total}", style = MaterialTheme.typography.labelLarge, color = ORANGE)
                } else LinearProgressIndicator(Modifier.fillMaxWidth(), color = ORANGE)
                Text("Bitte warten – erst wenn der Musikordner neu eingelesen ist, verschwindet dieses Fenster.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
