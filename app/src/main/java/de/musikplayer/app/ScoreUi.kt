package de.musikplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Ein Abschnitt der Sicherheits-Leiste: Symbol, Name (für Vorlesen) und Anzahl. */
class ScoreSeg(val icon: ImageVector, val label: String, val count: Int)

/**
 * Einheitliche Filterleiste nach Sicherheit (Namen & Interpreten, Stille & Lautstärke …):
 * kompakte Abschnitte mit Symbol und Anzahl, rechts der Knopf „nach Sicherheit sortieren“. Passt auch auf schmale Smartphones.
 */
@Composable
fun ScoreBar(segs: List<ScoreSeg>, selected: Int, onSelect: (Int) -> Unit, byScore: Boolean, onByScore: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            segs.forEachIndexed { i, s ->
                val sel = selected == i
                Row(
                    Modifier.weight(1f).fillMaxHeight()
                        .background(if (sel) ORANGE.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable { onSelect(i) }
                        .semantics { contentDescription = "${s.label}: ${s.count}" },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(s.icon, null, Modifier.size(18.dp), tint = if (sel) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text("${s.count}", style = MaterialTheme.typography.labelLarge, maxLines = 1, color = if (sel) ORANGE else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        IconButton(onClick = onByScore) {
            Icon(Icons.Filled.Percent, if (byScore) "Nach Buchstaben" else "Nach Sicherheit sortieren", tint = if (byScore) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Sicherheit eines Vorschlags in Prozent: grün sicher (ab [sure]), orange ansehen, rot prüfen. */
@Composable
fun ScoreChip(score: Int, sure: Int = 90) {
    val c = when { score >= sure -> Color(0xFF43A047); score >= 70 -> ORANGE; else -> MaterialTheme.colorScheme.error }
    Text(
        "$score %", Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.18f)).padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelMedium, color = c
    )
}
