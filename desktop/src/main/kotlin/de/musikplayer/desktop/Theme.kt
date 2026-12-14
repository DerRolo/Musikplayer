package de.musikplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/** Farbvorlage – dieselben wie in der Handy-App (Optionen › Design), am PC aber eigens gewählt. */
data class Palette(
    val id: String, val name: String,
    val darkPrimary: Color, val darkBg: Color, val darkSurface: Color, val darkVariant: Color,
    val lightPrimary: Color, val lightBg: Color, val lightSurface: Color, val lightVariant: Color
)

object Themes {
    val palettes = listOf(
        Palette("musikplayer", "Musikplayer", Color(0xFFFFB45C), Color(0xFF1C1A1F), Color(0xFF242128), Color(0xFF353039),
            Color(0xFFB45309), Color(0xFFFFF8F1), Color(0xFFFFFFFF), Color(0xFFF2E6DA)),
        Palette("ozean", "Ozean", Color(0xFF6CCBF5), Color(0xFF111D25), Color(0xFF172833), Color(0xFF243D4C),
            Color(0xFF0369A1), Color(0xFFF2F8FC), Color(0xFFFFFFFF), Color(0xFFDDEBF3)),
        Palette("wald", "Wald", Color(0xFF8DD39A), Color(0xFF131C16), Color(0xFF1A271E), Color(0xFF293B2D),
            Color(0xFF2E7D32), Color(0xFFF3F8F2), Color(0xFFFFFFFF), Color(0xFFDFEBDD)),
        Palette("beere", "Beere", Color(0xFFF59AC0), Color(0xFF21141B), Color(0xFF2C1A24), Color(0xFF412935),
            Color(0xFFAD1457), Color(0xFFFDF2F6), Color(0xFFFFFFFF), Color(0xFFF3DDE7)),
        Palette("lavendel", "Lavendel", Color(0xFFBCA6F2), Color(0xFF17151F), Color(0xFF211E2D), Color(0xFF332D46),
            Color(0xFF5E35B1), Color(0xFFF7F4FD), Color(0xFFFFFFFF), Color(0xFFE6E0F5)),
        Palette("sonnenuntergang", "Sonnenuntergang", Color(0xFFFF8A65), Color(0xFF201715), Color(0xFF2B1F1C), Color(0xFF41302B),
            Color(0xFFC2410C), Color(0xFFFFF5F0), Color(0xFFFFFFFF), Color(0xFFF6E2D9)),
        Palette("graphit", "Graphit", Color(0xFFB9C6CF), Color(0xFF17191B), Color(0xFF202326), Color(0xFF30353A),
            Color(0xFF455A64), Color(0xFFF4F5F6), Color(0xFFFFFFFF), Color(0xFFE3E6E8)),
        Palette("mitternacht", "Mitternacht", Color(0xFFFFB45C), Color(0xFF000000), Color(0xFF0E0E10), Color(0xFF242228),
            Color(0xFFB45309), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFEEEEEE)),
    )

    /** 0 = wie Windows, 1 = hell, 2 = dunkel */
    var mode by mutableStateOf(2)
    var paletteId by mutableStateOf("musikplayer")
    /** Windows im dunklen Modus? Wird von [AppTheme] gesetzt (nur für „wie Windows“). */
    @Volatile var systemDark: Boolean = true
    /** Dunkel? Liest [mode] als Zustand, damit alles, was die Akzentfarbe nutzt, beim Umschalten neu gezeichnet wird. */
    val dark: Boolean get() = when (mode) { 1 -> false; 2 -> true; else -> systemDark }

    val palette: Palette get() = palettes.firstOrNull { it.id == paletteId } ?: palettes.first()
    val accent: Color get() = if (dark) palette.darkPrimary else palette.lightPrimary

    fun scheme(p: Palette, dark: Boolean): ColorScheme = if (dark) {
        val bg = p.darkBg; val sv = p.darkVariant
        darkColorScheme(
            primary = p.darkPrimary, onPrimary = Color(0xFF1A1300),
            primaryContainer = lerp(bg, p.darkPrimary, 0.35f), onPrimaryContainer = Color.White,
            secondary = p.darkPrimary, onSecondary = Color(0xFF1A1300),
            secondaryContainer = lerp(bg, p.darkPrimary, 0.25f), onSecondaryContainer = Color.White,
            background = bg, onBackground = Color(0xFFECE7EE),
            surface = p.darkSurface, onSurface = Color(0xFFECE7EE),
            surfaceVariant = sv, onSurfaceVariant = Color(0xFFC9C2CC),
            outline = lerp(sv, Color.White, 0.25f),
            // Trennlinien und Rahmen halbtransparent: passen sich jeder Fläche an (statt fester Farbe)
            outlineVariant = Color.White.copy(alpha = 0.10f)
        )
    } else {
        val bg = p.lightBg; val sv = p.lightVariant
        lightColorScheme(
            primary = p.lightPrimary, onPrimary = Color.White,
            primaryContainer = lerp(bg, p.lightPrimary, 0.22f), onPrimaryContainer = Color(0xFF1C1B1F),
            secondary = p.lightPrimary, onSecondary = Color.White,
            secondaryContainer = lerp(bg, p.lightPrimary, 0.16f), onSecondaryContainer = Color(0xFF1C1B1F),
            background = bg, onBackground = Color(0xFF1C1B1F),
            surface = p.lightSurface, onSurface = Color(0xFF1C1B1F),
            surfaceVariant = sv, onSurfaceVariant = Color(0xFF4F4A52),
            outline = lerp(sv, Color.Black, 0.35f),
            outlineVariant = Color.Black.copy(alpha = 0.10f)
        )
    }

    fun set(mode: Int = this.mode, palette: String = this.paletteId) {
        this.mode = mode; paletteId = palette
        Prefs.themeMode = mode; Prefs.palette = palette; Prefs.save()
    }
}

/** Akzentfarbe des gewählten Designs (früher fest Orange – der Name bleibt, damit alles einheitlich mitzieht). */
val ORANGE: Color get() = Themes.accent

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    Themes.systemDark = isSystemInDarkTheme()
    val dark = Themes.dark
    MaterialTheme(colorScheme = Themes.scheme(Themes.palette, dark)) {
        // Scrollbalken wie man es von Windows-Programmen kennt: immer sichtbar, breit genug zum Greifen, orange beim Drüberfahren
        val style = androidx.compose.foundation.ScrollbarStyle(
            minimalHeight = 40.dp, thickness = 10.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(5.dp), hoverDurationMillis = 200,
            unhoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), hoverColor = ORANGE
        )
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.LocalScrollbarStyle provides style, content = content)
    }
}

/** Optionen › Design: Hell/Dunkel/wie Windows und Farbvorlagen als Farbkreise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignSection() {
    Text("Design", style = MaterialTheme.typography.titleMedium, color = ORANGE)
    val modes = listOf(Triple("Wie Windows", Icons.Filled.SettingsBrightness, 0), Triple("Hell", Icons.Filled.LightMode, 1), Triple("Dunkel", Icons.Filled.DarkMode, 2))
    SingleChoiceSegmentedButtonRow(Modifier.width(420.dp)) {
        modes.forEachIndexed { i, (label, icon, m) ->
            SegmentedButton(
                selected = Themes.mode == m, onClick = { Themes.set(mode = m) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                icon = { Icon(icon, null, Modifier.size(18.dp)) }
            ) { Text(label) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
        for (p in Themes.palettes) {
            val sel = p.id == Themes.paletteId
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { Themes.set(palette = p.id) }.padding(4.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (Themes.dark) p.darkBg else p.lightBg)
                        .border(3.dp, if (Themes.dark) p.darkPrimary else p.lightPrimary, CircleShape),
                    contentAlignment = Alignment.Center
                ) { if (sel) Icon(Icons.Filled.Check, p.name, tint = if (Themes.dark) p.darkPrimary else p.lightPrimary) }
                Text(p.name, style = MaterialTheme.typography.labelSmall, color = if (sel) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
