package de.musikplayer.desktop

/**
 * Stimmungswörter für die Suche („traurig“, „sad“, „ruhig“, „tanzbar“ …): Sie finden Lieder über die Schlagwörter
 * (deutsch und englisch gleichwertig) UND über den Klang ([SoundFeel]: Tempo, Energie, Helligkeit, Takt) – auch dann,
 * wenn kein Dienst das Lied so beschrieben hat. Der Klang ist eine Schätzung; Treffer darüber sind Näherungen.
 * Wörter ohne Akzente/Umlaute (wie die Suche sie vergleicht). Gleiche Liste am Smartphone.
 */
object MoodWords {
    class Mood(val label: String, val words: Set<String>, val test: (SoundFeel.Feel) -> Boolean)

    /** Tempo in den Bereich 70–150 bringen (halbes/doppeltes Tempo zählt gleich). */
    private fun tempo(b: Float): Float { var x = b; var n = 0; while (x > 150f && n++ < 4) x /= 2f; while (x < 70f && n++ < 8) x *= 2f; return x }

    val MOODS: List<Mood> = listOf(
        Mood("traurig", setOf("traurig", "sad", "melancholisch", "melancholic", "melancholy", "melancholie", "schwermutig", "wehmutig", "sorrow", "depressiv", "depressive", "trauer"))
            { it.energy < 0.45f && tempo(it.bpm) < 110f && it.bright < 0.55f },
        Mood("ruhig", setOf("ruhig", "calm", "sanft", "soft", "gentle", "leise", "quiet", "beruhigend", "peaceful", "friedlich"))
            { it.energy < 0.4f },
        Mood("kraftvoll", setOf("kraftvoll", "energiegeladen", "energetic", "energie", "energy", "powerful", "power", "laut", "loud", "aggressiv", "aggressive", "intense", "intensiv"))
            { it.energy > 0.7f },
        Mood("tanzbar", setOf("tanzbar", "danceable", "dance", "tanzen", "groove", "groovy", "party"))
            { it.pulse > 0.55f && tempo(it.bpm) in 95f..135f && it.energy > 0.45f },
        Mood("schnell", setOf("schnell", "fast", "upbeat", "flott"))
            { it.bpm >= 135f && it.pulse > 0.35f },
        Mood("langsam", setOf("langsam", "slow"))
            { tempo(it.bpm) <= 90f && it.energy < 0.55f },
        Mood("dunkel", setOf("dunkel", "dark", "duster", "finster", "gloomy"))
            { it.bright < 0.35f && it.energy < 0.6f },
        Mood("fröhlich", setOf("frohlich", "happy", "heiter", "cheerful", "gute laune", "uplifting", "positiv", "positive"))
            { it.bright > 0.55f && it.energy > 0.5f && tempo(it.bpm) >= 105f }
    )

    /** Stimmung zu einem Suchwort (ohne Akzente, klein), sonst null. */
    fun moodOf(w: String): Mood? = MOODS.firstOrNull { w in it.words }
}
