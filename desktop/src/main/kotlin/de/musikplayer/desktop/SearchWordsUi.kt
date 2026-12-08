@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.musikplayer.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class WordCount(val word: String, val n: Int)
private class WordStats(val moods: List<WordCount>, val genres: List<WordCount>, val tags: List<WordCount>)

private fun tracks(): List<RTrack> = Local.library?.tracks.orEmpty()

/** Zählt: Stimmungen über den Klang, häufigste Genres und Schlagwörter (Bibliothek dieses PCs). */
private fun wordStats(): WordStats {
    val tr = tracks()
    val moods = MoodWords.MOODS.map { m -> WordCount(m.label, tr.count { t -> t.rel.isNotEmpty() && PcSoundFeels.of(t.rel, t.size)?.let(m.test) == true }) }
    val g = HashMap<String, Int>(); val tg = HashMap<String, Int>()
    for (t in tr) {
        (t.genres + t.genre).map { it.trim() }.filter { it.isNotEmpty() }.toSet().forEach { g.merge(it, 1, Int::plus) }
        PcTags.termsOf(t.artist, t.album).forEach { tg.merge(it, 1, Int::plus) }
    }
    return WordStats(moods, g.entries.sortedByDescending { it.value }.take(40).map { WordCount(it.key, it.value) },
        tg.entries.sortedByDescending { it.value }.take(80).map { WordCount(it.key, it.value) })
}

/** Wie oft ein Suchwort trifft – und worüber. */
private fun testWord(q: String): List<Pair<String, Int>> {
    val w = PcTags.fold(q.trim())
    if (w.length < 2) return emptyList()
    var name = 0; var genre = 0; var tag = 0; var sound = 0; var all = 0
    for (t in tracks()) {
        val a = w in PcTags.fold(t.title + " " + t.artist + " " + t.album)
        val b = w in PcTags.fold(t.genre + " " + t.genres.joinToString(" "))
        val c = PcTags.has(t, w)
        val d = PcTags.moodHit(t, w)
        if (a) name++; if (b) genre++; if (c) tag++; if (d) sound++
        if (a || b || c || d) all++
    }
    return listOf("Treffer insgesamt" to all, "im Titel, Interpret oder Album" to name, "im Genre" to genre, "in Schlagwörtern" to tag, "über den Klang" to sound)
}

/**
 * „Suchwörter ansehen“: Was die Suche außer Titel und Interpret kennt – Stimmungen über den Klang (sobald die
 * Klangprofile berechnet sind), die häufigsten Genres und Schlagwörter, und ein Feld zum Ausprobieren eines Wortes.
 */
@Composable
fun SearchWordsDialog(onClose: () -> Unit) {
    var stats by remember { mutableStateOf<WordStats?>(null) }
    var q by remember { mutableStateOf("") }
    var test by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    LaunchedEffect(Unit) { stats = withContext(Dispatchers.Default) { try { wordStats() } catch (e: Exception) { WordStats(emptyList(), emptyList(), emptyList()) } } }
    LaunchedEffect(q) { delay(250); test = withContext(Dispatchers.Default) { testWord(q) } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Suchwörter") },
        text = {
            Column(Modifier.width(720.dp).heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Wort ausprobieren, z. B. traurig") })
                for ((label, n) in test) Text("$label: $n", style = MaterialTheme.typography.bodySmall,
                    color = if (label == "Treffer insgesamt") ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                val s = stats
                if (s == null) Text("Wird gezählt …", Modifier.padding(top = 8.dp)) else {
                    WordGroup("Stimmungen über den Klang (deutsch oder englisch, z. B. traurig = sad)", s.moods) { q = it }
                    WordGroup("Häufigste Genres", s.genres) { q = it }
                    WordGroup(if (s.tags.isEmpty()) "Schlagwörter: noch keine" else "Häufigste Schlagwörter", s.tags) { q = it }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } }
    )
}

@Composable
private fun WordGroup(title: String, words: List<WordCount>, onPick: (String) -> Unit) {
    Text(title, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (w in words) SuggestionChip(onClick = { onPick(w.word) }, label = { Text("${w.word} · ${w.n}") })
    }
}
