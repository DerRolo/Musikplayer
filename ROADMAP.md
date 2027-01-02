# ROADMAP – Musikplayer

Abhakliste für alle geplanten Updates. Wird bei jedem Update mitgepflegt.

**Legende**
- `[x]` erledigt und auf dem Gerät bestätigt
- `[~]` im Code umgesetzt, Test auf dem Gerät steht noch aus
- `[ ]` offen

---

## Geplant – „Musik ordnen“ neu gestalten *(offen, noch nicht begonnen)*

Gilt für Neue Lieder, Interpreten & Ordner, Nach Interpret einsortieren, Dateinamen übernehmen, Duplikate und Aufräumen. Diese Bereiche stammen noch aus der Zeit vor Klang-IDs und Sync. Ziel: dieselbe Stärke wie am PC (Eingang), im Stil der Handy-App – viel Oberfläche, wenig Text, spielerisch, aber mit genug Information.

- [ ] **Sichere Sammel-Entscheidungen statt Einzelprüfung:** Bei über 4000 Liedern muss man Eindeutiges auf einmal erledigen können („Empfehlung für alle“, auch je Interpret) und nur das Unsichere einzeln ansehen. Übersicht vorher, Ergebnis danach.
- [ ] **Empfehlungen wie in der PC-App (Eingang):** Bei zwei Fassungen desselben Liedes Empfehlung mit Grund (Qualität, Länge, Angaben, Klang-ID), beide nebeneinander mit Cover, Qualitätsbalken, Länge, Größe; Probehören.
- [ ] **Duplikate und Aufräumen auf Klang-IDs und Qualität umstellen** statt nur auf Namen und Länge; Filter wie „Neue besser“, „Vorhandene besser“, „Gleichwertig“, „Andere Version“.
- [ ] **Filter und Gruppierung:** nach Interpret, nach Empfehlung, nach Art des Problems.
- [ ] **Dateinamen übernehmen:** Trennzeichen zwischen Interpret und Titel erkennen – Unterstrich, Bindestrich, Leerzeichen kommen gemischt vor. Vorschläge mit Vorher/Nachher, eindeutige Fälle auf einmal, unsichere einzeln.
- [ ] **Nach Interpret einsortieren** mit gleicher Bedienung (Übersicht, Sammelbestätigung, Rückgängig).
- [ ] **Neue Lieder:** Zuordnen und Einsortieren in einem Durchgang, mit Empfehlungen.
- [ ] **Optionen:** „Musik ordnen“ als eigene Unterseite statt als Abschnitt im Hauptmenü; „Verwalten“ (Papierkorb, Gesperrt, Developer Options) bleibt eigener Bereich. *(Seit Update 58 stehen beide schon als Abschnitte im Menü – offen ist nur die eigene Seite. Vorher klären: soll „Musik ordnen“ nur ein Einstieg mit Kacheln sein oder gleich die Werkzeuge zeigen?)*
- [ ] Regeln aus AI_RULES beachten: gleiche Bausteine (`TrackListBody`, `ScrollColumn`, `PageHeader` mit ⓘ), nichts im Jam bearbeiten, Daten nie ohne Bestätigung ändern.

## Geplant – Playlist-Kopfleiste wie bei Spotify *(offen)*

- [~] Weiches Ein- und Ausklappen per Animation (Update 58).
- [ ] Echtes mitscrollendes Einklappen: Die Höhe der Kopfleiste folgt dem Finger stufenlos (Nested Scroll), statt nach einer Schwelle umzuschalten. Gilt dann auch für Album, Interpret und Ordner mit Kopfbereich.

## Update 07 – Android-Standard-Musikplayer *(umgesetzt, Gerätetest läuft)*

- [~] Die App erscheint bei „Öffnen mit“ für Audio-Dateien (MP3, FLAC, WAV, M4A, AAC, OGG, OPUS usw.) und kann dort mit „Immer“ als bevorzugte App gesetzt werden.
- [~] Die App meldet sich bei Android als Musik-App (`CATEGORY_APP_MUSIC`).
- [~] Eine von außen geöffnete Datei spielt **einzeln**, ohne Ordner-Warteschlange.
- [~] Liegt die Datei in der Bibliothek, läuft der Bibliothekstitel mit allen Aktionen (Herz, Playlist, Sperren, Umbenennen).
- [~] Liegt sie nicht in der Bibliothek, wird sie nur abgespielt und **nirgends gespeichert** (keine Bibliothek, Playlists, Zähler oder Fortsetzen). Titel, Interpret und Cover kommen aus der Datei. Im Player steht „Nicht in deiner Bibliothek“.
- [~] Nach dem Öffnen geht der Vollbild-Player auf. Die Zurück-Taste führt in den bisherigen Reiter.
- [~] Das Abspielen klappt auch, wenn „Zugriff auf alle Dateien“ noch nicht erteilt ist. Dann erscheint die Mini-Leiste unter dem Berechtigungshinweis.
- [~] Von außen geöffnete Lieder haben eigene Shuffle- und Wiederholen-Einstellungen. Ein „Alle wiederholen“ der Bibliothek lässt die Datei also nicht endlos laufen.
- [~] Wiedergabe fortsetzen: Die Play-Taste an Kopfhörer, Bluetooth oder Auto startet das zuletzt gespielte Bibliothekslied an der gemerkten Stelle samt seiner Liste, auch wenn die App nicht läuft. Ohne gespeicherten Stand startet „Alle Titel“.
- [~] Android 11+ bietet in den System-Mediensteuerungen „Zuletzt gespielt“ zum Fortsetzen an.
- [x] Sperrbildschirm, Benachrichtigung, Kopfhörer und Android Auto laufen über die vorhandene Media3-Sitzung. Das war schon vorher vorhanden, es wurde nichts daran geändert.

**Auf dem Gerät zu prüfen**
1. Im Dateimanager eine MP3 antippen → Musikplayer wird angeboten → „Immer“ wählen → nächste MP3 öffnet direkt.
2. Eine Audio-Datei aus WhatsApp/Telegram oder den Downloads öffnen. Das Lied muss spielen und darf nicht in der Bibliothek auftauchen.
3. Eine Datei öffnen, die schon in der Bibliothek liegt. Herz und Playlist müssen im Player sichtbar sein.
4. App wegwischen, dann die Play-Taste am Bluetooth-Kopfhörer drücken. Das letzte Lied muss weiterlaufen.
5. Ergebnis notieren: Bietet der Hersteller (z. B. Samsung) irgendwo eine „Standard-Musik-App“-Auswahl an? Android selbst hat dafür keinen eigenen Schalter.

---

## Update 135–138 – Wiedergabe-Stand je Liste, PC-Umsortieren, Autostart *(umgesetzt, Gerätetest offen)*

- [~] **Update 135:** Zufall und Wiederholen werden je Liste gemerkt (Handy und PC), auch über Benachrichtigung, Sperrbildschirm und Auto.
- [~] **Update 136:** PC: ganze Zeile ziehen, Lieder rücken live auseinander, Liste scrollt am Rand mit.
- [~] **Update 137:** Abgleich protokolliert die Dauer je Schritt. Offen: nur Änderungen übertragen.
- [~] **Update 138:** Autostart im Auto holt die Ausgabe vom PC zurück und spielt erneut ab, wenn eine andere App den Ton übernimmt.

## Update 134 – Playlists am PC, Menüs, Interpreten *(umgesetzt, Gerätetest offen)*

- [~] Verschieben und Entfernen am PC, ausklappbare Aktionsmenüs, Interpreten trennen.
- [ ] Übrige Menüs (Playlist, Interpret, Album) genauso ordnen.

---

## Update 133 – Video flüssiger *(umgesetzt, Gerätetest offen)*

- [~] Weniger Sprünge im Video.
- [~] Video auch im kleinen Player (Smartphone und PC).
- [ ] Video auch am PC auswählen.

---

## Update 132 – Video zum Lied *(umgesetzt, Gerätetest offen)*

- [~] Video je Lied wählen und positionieren, Anzeige auf Smartphone und PC.

---

## Update 131 – Genre-Auswahl *(umgesetzt, Gerätetest offen)*

- [~] Genres suchen und wählen (Smartphone und PC).

---

## Update 130 – Abgleich abbrechen *(umgesetzt, Gerätetest offen)*

- [~] Abbrechen-Knopf; PC prüft die Dateigröße beim Holen.

---

## Update 129 – Korrekturen nach Prüfung *(umgesetzt, Gerätetest offen)*

- [~] Hörbuch-Interpretenseite, Trennung Musik/Hörbuch, eigener Suchabschnitt.
- [~] Empfehlungen vor dem Abspielen neu prüfen.

---

## Update 128 – PC-Hörbuchsuche *(umgesetzt, Gerätetest offen)*

- [~] PC: Interpreten, die nur in Hörbüchern vorkommen, in der Suche.

---

## Update 127 – Hörbuch-Suche, Trennung, lange Stücke *(umgesetzt, Gerätetest offen)*

- [~] Hörbücher und eigene Audios in der Suche (Titel, Interpreten, Alben), hinter der Musik.
- [~] Gesperrte Lieder nie in Mixen (Smartphone).
- [~] Lieder über 20 min nicht in Mixen und Empfehlungen.
- [x] PC: Hörbuch-Interpreten als eigene Ergebnisse (Update 128).

---

## Update 126 – Profilbild *(umgesetzt, Gerätetest offen)*

- [~] Profilbild öffnet die Einstellungs-Übersicht.

---

## Update 125 – Empfehlungen und Update-Fenster *(umgesetzt, Gerätetest offen)*

- [~] Angezeigte Empfehlungen laufen der Reihe nach, neu ladbar.
- [~] PC: Update-Hinweis als Fenster.

---

## Update 124 – Verbindung PC/Smartphone *(umgesetzt, Gerätetest offen)*

- [~] Lautstärke beim Verbinden und nach Abbrüchen halten.
- [~] Stummes Smartphone nach dem Trennen; länger wach bei gesperrtem Bildschirm.
- [~] Empfehlungen unter jeder Playlist, besser sichtbare Taskleisten-Knöpfe.

---

## Update 123 – Taskleiste, Empfehlungen, Genre-Abgleich *(umgesetzt, Gerätetest offen)*

- [~] Zurück, Pause und Weiter in der Windows-Taskleisten-Vorschau.
- [~] Empfehlungen unter Hersteller-Playlists, Autoplay statt Wiederholen.
- [~] Genres beim Abgleich nachreichen.

---

## Update 122 – Playlist-Suche, Entdecken, Klang-ID-Abgleich *(umgesetzt, Build und Gerätetest offen)*

- [~] Suche in geöffneten Playlists und Hörbüchern (Smartphone und PC).
- [~] Hersteller-Playlists unter „Entdecken“, in der Playlist-Suche und in „Zu Playlist hinzufügen“ auffindbar.
- [~] Klang-IDs: Jeder Durchgang reicht nach, was noch nicht im Sync-Ordner liegt.
- [~] Weihnachtslieder nur in der Weihnachtszeit vorschlagen, ein Mix zur Jahreszeit.

---

## Update 118–121 – Autostart im Auto, Hörbuch-Fixes, Warteschlange wie bei Spotify *(umgesetzt, Gerätetest offen)*

- [~] **Autostart im Auto:** Verbindet sich das Handy per Bluetooth mit einem Auto und startet Android Auto, spielt die App das letzte Lied (Optionen › Wiedergabe › „Im Auto automatisch abspielen“). Kopfhörer und Boxen lösen nichts aus.
- [~] **Ausgabe am PC:** Hörbücher und gesperrte Lieder kann der PC abrufen; ein Ladefehler am PC springt nicht mehr durch die Liste, sondern zeigt eine Meldung.
- [~] **Hörbücher als „zuletzt gespielt“:** Autostart und Play-Taste machen auch dort weiter.
- [~] **Warteschlange:** bleibt beim Start einer anderen Liste, bei Songradio und Interpreten-Radio, im Jam, beim Umschalten von Zufall und nach dem Schließen der App erhalten; Handy und PC übergeben sie sich gegenseitig. Regeln und Tests: `desktop/.../QueueBlock.kt`, `tools/tests/QueueBlockTest.kt`.
- [~] **Android Auto (Update 121):** Der Dienst stellt beim Start das letzte Lied bereit (Voraussetzung für das Fortsetzen durch Android Auto); die Optionen zeigen den letzten Autostart-Versuch.
- [ ] **Offen:** Englisch (siehe unten bei „Sprache Deutsch/Englisch“) und Test der Wiedergabe-Modi am Gerät.

## Geplant – Sprache Deutsch/Englisch *(offen, noch nicht begonnen)*

- [ ] Alle App-Texte (Handy und PC, rund 3.000) aus dem Code in Strings-Dateien (Deutsch, Englisch) verlagern und in den Optionen umschaltbar machen. Schrittweise nach Bildschirmen.

## Update 33 – Versionsprüfung zwischen Handy und PC *(umgesetzt, Gerätetest offen)*

- [~] Handy und PC schicken sich bei jeder Anfrage ihre Version (`X-Ver` bzw. `ver` im Stand).
- [~] **PC:** Passen die Versionen nicht, ist alles außer Optionen gesperrt (kein Abspielen am PC, kein Abgleich, untere Leiste aus). Anzeige „Handy 1.x · PC 1.y“. Ist der PC älter: Knopf „PC aktualisieren“ (lädt und startet den Installer). Ist das Handy älter: Hinweis „Optionen › App-Update“ – danach geht es von selbst weiter.
- [~] **Handy:** Optionen › Meine Geräte zeigt beim PC „Versionen unterschiedlich“; ist das Handy älter, gibt es „Handy aktualisieren“. „Abgleichen“ meldet den Unterschied statt zu starten.
- [~] **„Trotzdem nutzen …“** (beide Seiten) mit Warnung, dass Komisches passieren kann; gilt nur für genau dieses Versionspaar und für beide Geräte. Nach dem nächsten Update greift die Prüfung wieder.
- Hinweis: Ältere App-Versionen schicken keine Version mit – sie gelten als „älter“.

## Update 32 – Klang-Erkennung: sicherer Abgleich ohne Doppelte *(umgesetzt, Gerätetest offen)*

Ziel: PC und Handy abgleichen, ohne dass umbenannte oder anders benannte Lieder doppelt kommen – und ohne dass die Sortierung am Handy kaputtgeht. Gelöscht oder überschrieben wird nie.

**Die vier Stufen** (geprüft wird in dieser Reihenfolge, die erste, die greift, entscheidet):

| Stufe | Wie | Erkennt | Ergebnis |
|---|---|---|---|
| 1. Gleiche Datei | Ton-Schlüssel: Prüfsumme über die reinen Musikdaten, ohne Name, Tags und Cover (MP3 ohne ID3/APE, FLAC ohne Metadaten) | dieselbe Datei, auch umbenannt oder neu getaggt – egal auf welcher Seite | sicher gleich |
| 2. Früherer Name | Das Handy merkt sich beim Umbenennen den alten Dateinamen (`Store.oldNames`) | Datei am PC heißt noch wie früher am Handy (oder umgekehrt), Länge ±3 s | sicher gleich |
| 3. Gleicher Klang | Klang-Fingerabdruck (eigenes, AcoustID-artiges Verfahren, offline): 45 s Ton → ~960 Werte; Vergleich der Bits | dasselbe Lied in anderer Qualität, anderem Format, anderer Lautstärke, mit anderem Anfang | Abweichung ≤ 30 %: sicher gleich · ≤ 37 %: „Vielleicht“ |
| 4. Name und Länge | wie die Duplikat-Suche (Interpret + Titel + Länge bzw. ähnlicher Dateiname + Größe) | Lieder ohne Klang-ID (noch nicht berechnet, alte PC-App) | ohne Klang-ID sicher gleich; widerspricht der Klang oder passt nur der Titel: „Vielleicht“ |

- **„Vielleicht schon da“:** nicht angehakt – du entscheidest als letzte Instanz (★ zeigt, welche Seite die besseren Angaben hat).
- **„Bessere Angaben“:** Bei sicher gleichen Liedern vergleicht die App die Angaben (Interpret gesetzt und nicht im Titel, Titel ohne „(Official Video)“, „[HD]“, „320kbps“, Unterstriche, Titelnummern; Album, Genre). Ist eine Seite deutlich besser, wird vorgeschlagen (angehakt): PC-Angaben aufs Handy (Interpret, Album, Dateiname – „Name schon vergeben“ bleibt) bzw. die PC-Datei wie am Handy benennen.
- **Klang-IDs** werden einmal im Hintergrund berechnet (Handy ~0,5 s je Lied, ~3 KB; bei 3000 Liedern ~25 min und ~9 MB), danach nur für neue/geänderte Lieder. Stand: Optionen › Meine Geräte bzw. PC › Abgleich („♫ Klang-IDs … von …“). Solange nicht alle fertig sind, steht im Plan ein Hinweis; diese Lieder laufen über Stufe 1, 2 und 4.
- **Der Plan wird immer auf dem Handy berechnet** (es kennt Klang-IDs und frühere Namen) – auch wenn am PC „Mit Handy abgleichen“ gedrückt wird (`/c/sync/plan`, `/c/sync/run`). Der PC liefert seine Klang-IDs über `/pc/fp`.
- **Jam:** Beim Übernehmen fragt das Handy die Klang-IDs der fehlenden Lieder beim Besitzer ab (`/jam/fp`) und überspringt, was es am Ton schon erkennt.
- Getestet (hier, mit erzeugten Testliedern): MP3 192k/64k, AAC 96k, Ogg leiser, Opus 48k mit Filter, 3,3 s verschoben → alle sicher erkannt (Abweichung 0,09–0,21), fremde Lieder ≥ 0,47. Ton-Schlüssel gleich nach neuem Taggen. Auf echten Geräten noch nicht getestet.
- Code: `SoundId.kt` (in app/ und desktop/ identisch, nur package anders), `SoundPrints.kt` / `PcSoundPrints.kt`, `SyncMatch.kt`.

**Auf dem Gerät zu prüfen**
1. Optionen › Meine Geräte: „♫ Klang-IDs …“ läuft durch; PC › Abgleich ebenso.
2. Ein Lied am Handy umbenennen, am PC alte Datei lassen → Abgleich zeigt es unter „Schon auf beiden · früherer Name“.
3. Dasselbe Lied in anderer Qualität am PC → „gleicher Klang“.
4. Cover-Version mit gleichem Titel → „Vielleicht schon da“, nicht angehakt.
5. Lied mit „Unbekannt“ am Handy, am PC mit Interpret → „Bessere Angaben“.

## Update 31 – Genres-Reiter wie die anderen, Equalizer im Mini-Player *(umgesetzt, Gerätetest offen)*

- [~] Umschalter: Symbol über dem Namen, alle vier Namen immer lesbar (vorher nur der gewählte).
- [~] Genres-Reiter im selben Aufbau wie Bibliothek/Interpreten/Alben: Suchfeld, Umschalter, Buchstabenleiste, feste Leiste (Anzahl, Kachel/Liste, Sortierung Meiste Lieder/Name/Meistgehört). Nichts springt mehr beim Wechseln. Gedrückt halten auf einer Kachel = Menü (Abspielen, Genres …).
- [~] Mini-Player: Equalizer-Welle dezent als Hintergrund über die ganze Höhe, gespielter Teil in der Akzentfarbe. Großer Player und Mini-Player teilen sich die Analyse (Zähler in `Spectrum`).

## Update 30 – Autoplay, Sprache, Versionsverlauf, PC-Player neu *(umgesetzt, Gerätetest offen)*

- [~] **Danach ähnliche Musik** (Optionen, Standard an): Ist die Liste fast zu Ende, hängt der Wiedergabe-Dienst ~10 passende Lieder an (gleiche Genres wie die letzten 5, Interpret, Favoriten, Beliebtheit, Zufall; höchstens 2 je Interpret, Hörbücher und kürzlich Vorgeschlagenes ausgenommen). In der Warteschlange mit ✦. Nicht bei Wiederholen, „Nur dieses Lied“, im Jam und bei Dateien von außen. Läuft auch bei geschlossener App und wenn der PC spielt.
- [~] **Sprachsteuerung:**
  - Mikrofon im Suchfeld (Google-Spracheingabe, Deutsch). „Spiel …“ spielt direkt, sonst wird gesucht.
  - Versteht Lieblingssongs, Playlist-Namen, Genres, Interpreten, Alben, „Titel von Interpret“, Titel, „zufällig“.
  - „Spiele … mit Musikplayer“ in der Google-App / im Assistant (MEDIA_PLAY_FROM_SEARCH) und Sprachsuche/Suche in Android Auto über die Mediensitzung.
  - Ein eigenes Aktivierungswort („Hey Musikplayer“) gibt es nicht: Android erlaubt das Dauer-Mithören nur dem System-Assistenten. Ob Gemini den Befehl an die App weitergibt, entscheidet Google (nicht zugesagt).
- [~] **Versionsverlauf** (Optionen › App-Update): je Version aufklappbar, mit Symbolen für Neu / Verbessert / Behoben / Entfernt. Quelle `app/src/main/assets/CHANGELOG.md`; der oberste Abschnitt wird automatisch der Text des GitHub-Releases. Versionsnummern werden – wenn online – aus den Releases zugeordnet.
- [~] **Update-Schleife behoben:** Builds laufen nacheinander (`concurrency` im Workflow), so bekommt jeder Build eine eigene Versionsnummer. Anzeige mit Build-Nummer; wurde ein Update gestartet, aber nicht installiert, sagt die App das.
- [~] **Umbenennen:** Gibt es den Dateinamen im Ordner schon, wird nicht umbenannt („Name schon vergeben“) – im Bearbeiten-Dialog direkt am Feld, im Player wird der Speichern-Knopf grau.
- [~] **Equalizer** als fließende Welle direkt aus dem Fortschrittsbalken, gespielter Teil in der Akzentfarbe; in der Pause unsichtbar (keine Striche). Handy und PC; am PC mit echtem Pegel, wenn der PC spielt.
- [~] **PC:**
  - Großer Player klappt aus der unteren Leiste auf (Pfeil ⌄ klappt zu); der Reiter „Läuft“ entfällt. Solange er offen ist, ist die untere Leiste weg – keine doppelte Lautstärke/Steuerung.
  - Ausgabe-Knopf und Lautstärke direkt im großen Player, „Spielt auf diesem PC“ entfällt.
  - Darunter beim Scrollen Empfehlungen aus der Handy-Bibliothek: „Mehr wie das“ (Genre), „Mehr von …“, „Wiederentdecken“, „Neu in der Bibliothek“.
  - Designs wie am Handy (wie Windows / hell / dunkel, 8 Farbvorlagen), am PC eigens gewählt.
  - Cover hing beim Liedwechsel fest – behoben.

**Auf dem Gerät zu prüfen**
1. Album bis zum vorletzten Lied laufen lassen → Warteschlange zeigt ✦-Lieder mit passendem Genre.
2. Suchfeld › Mikrofon › „Spiel Interstellar“ → spielt. „Hans Zimmer“ → sucht.
3. Google-App: „Spiele Rock mit Musikplayer“.
4. Optionen › App-Update: Build-Nummer, Verlauf aufklappen.
5. Zwei Lieder gleichen Titels im selben Ordner → Umbenennen meldet „Name schon vergeben“.
6. PC: Leiste anklicken → großer Player; runterscrollen → Empfehlungen; Optionen › Design umschalten; mehrere Lieder wechseln → Cover wechselt mit.

## Update 29 – Genres *(umgesetzt, Gerätetest offen)*

- [~] **Automatische Zuordnung, sofort gültig (vorläufig):** Im Hintergrund liest die App das Genre aus den Dateien. Fehlt es, wird es anhand des Interpreten online erkannt (iTunes-Suche, etwa alle 3 s ein Interpret). Automatische Genres tragen ein ✦.
- [~] **Bearbeiten:** Lied-Menü › Bearbeiten › Genres, ebenso im Menü von Interpret/Album und in der Mehrfachauswahl („⋮“ › Genres). Chips antippen = setzen/entfernen, „–“ = nur bei einigen der Lieder. **Eigene Genres** über das Feld „Neues Genre“. „Automatisch“ setzt zurück auf die Erkennung. Deine Wahl wird nie überschrieben.
- [~] **Bibliothek › Genres** (vierter Reiter im Umschalter, nur der gewählte zeigt Text): farbige Kacheln mit Anzahl, Antippen zeigt die Lieder mit Abspielen/Zufällig.
- [~] **Suche** findet Genres („Genres“-Abschnitt); Antippen öffnet das Genre, Zurück führt zur Suche.
- [~] **Großer Player:** Genre klein unter dem Interpreten (Antippen = bearbeiten); am PC unter dem Album.
- [~] Optionen: „Genres automatisch erkennen“ (Schalter, Fortschritt als Zustand, Erklärung hinter ⓘ).

**Auf dem Gerät zu prüfen**
1. Nach dem Start kurz warten → Optionen zeigt „Lese Genres aus Dateien …“, danach „Erkenne Genres …“.
2. Bibliothek › Genres: Kacheln erscheinen; ein Genre öffnen und abspielen.
3. Mehrere Lieder auswählen › ⋮ › Genres: eigenes Genre anlegen, speichern → Lieder stehen unter diesem Genre, ✦ ist weg.
4. „Automatisch“ im Dialog → wieder das erkannte Genre.
5. In der Suche ein Genre eintippen → Abschnitt „Genres“.

## Update 28 – Aufgeräumtes Aktionsmenü *(umgesetzt, Gerätetest offen)*

- [~] **Ein Lied-Menü für überall** (Liste, Kacheln, Player) – vorher waren es drei unterschiedliche:
  - Oben eine **Symbolreihe**: Als Nächstes · Warteschlange · Playlist · Favorit (Herz).
  - Darunter Gruppen zum Aufklappen: **Bearbeiten ›** (Interpret zuordnen, Genres, Cover, Datei bearbeiten, Lautstärke angleichen) und **Dieses Lied ›** (Anfang/Ende nicht kürzen, Nicht im Jam teilen).
  - Direkt: Aus Playlist entfernen (wo passend), Datei im Ordner zeigen; unten Sperren und Löschen.
- [~] **Interpret/Album/Playlist-Menü** im gleichen Aufbau: Symbolreihe Abspielen · Zufällig · Als Nächstes · Warteschlange, dann Playlist, Favorit, **Bearbeiten ›** (Album bearbeiten, Genres, Nicht im Jam teilen), Sperren/Löschen.

## Update 27 – Eine Lautstärke für Handy und PC *(umgesetzt, Gerätetest offen)*

- [~] Wie bei Spotify gibt es eine Lautstärke für die aktuelle Ausgabe:
  - **Spielt das Handy:** Der Regler am PC stellt die Medienlautstärke des Handys (wie die Tasten am Handy). Drückst du am Handy die Tasten, wandert der Regler am PC mit.
  - **Spielt der PC:** Der Regler stellt die PC-Lautstärke; die **Lautstärketasten am Handy** regeln dann den PC (bei offener App, mit kurzer Anzeige „PC: 60 %“). Die Handy-Lautstärke bleibt dabei unverändert.
  - Das Handy merkt sich die PC-Lautstärke, beim nächsten Wechsel auf den PC gilt sie wieder.
- [~] PC: Lautstärkeregler unten rechts und im großen Player, Symbol zeigt laut/leise/stumm.
- Unterschied zum Jam: Dort stellt nur der Host die Lautstärke; bei „Meine Geräte“ dürfen beide Geräte, weil es deine eigenen sind.
- Grenze: Bei ausgeschaltetem Bildschirm oder in einer anderen App regeln die Tasten am Handy weiter das Handy selbst, nicht den PC.

## Update 26 – PC: großer Player, App-Symbol, Abgleich mit dem Musikordner *(umgesetzt, Gerätetest offen)*

- [~] **Großer Player am PC** im Stil der Handy-App: großes Cover, ohne Cover die drehende Schallplatte („If it's nice – PLAY it twice!“), mit Cover die kleine Platte unten rechts. Titel, Interpret (orange), Album, **Herz** (setzt den Lieblingssong auf dem Handy), Equalizer-Balken, Fortschritt, große Steuerung, Warteschlange daneben ein-/ausblendbar. Öffnen: Reiter „Läuft“ oder auf Cover/Titel in der unteren Leiste klicken.
- [~] **Gleiches App-Symbol** wie am Handy (violett mit weißer Note und oranger Fahne) – für Fenster, Startmenü und Installer.
- [~] **Abgleich mit dem Musikordner am PC** (beide Richtungen, gelöscht wird nie):
  - PC-App → Reiter „Abgleich“: Musikordner frei wählen (jedes Laufwerk). Die App liest Titel, Interpret und Album aus den Tags; fehlen sie, gelten die Ordner (Interpret\Album\Lied) bzw. „Interpret - Titel“.
  - „Mit Handy abgleichen“ zeigt vorher „Aufs Handy: N Lieder“ und „Auf den PC: M Lieder“ (je abwählbar, Liste aufklappbar), dann „Kopieren“ mit Fortschritt für beide Richtungen.
  - Auf dem Handy: Optionen → Meine Geräte → beim verbundenen PC „Abgleichen“ (gleiche Vorschau). Die PC-App muss dafür offen sein.
  - Aufs Handy kommt alles nach Music/<Interpret>/<Album>/ (wie beim Übernehmen im Jam, mit Duplikat-Erkennung); ohne Interpret unter „Neue Lieder“. Auf den PC kommt es als Interpret\Album\Datei in den Musikordner.
  - Der PC hat dafür einen kleinen, dauerhaften Server auf Port 47830 (derselbe wie beim Koppeln; nur gekoppelte Handys mit ihrem Schlüssel kommen dran).
- Geplant (Teil 2): Lieder aus dem PC-Musikordner auf dem Handy streamen, ohne sie zu kopieren; „Offline verfügbar“ für einzelne Playlists.

**Test:** PC-App → Abgleich → Ordner wählen (z. B. auf D:) → ein paar Lieder hineinlegen → „Mit Handy abgleichen“ → Kopieren → auf dem Handy erscheinen sie. Am Handy unter Meine Geräte „Abgleichen“ → neue Handy-Lieder landen im PC-Ordner. Großen Player öffnen, Herz antippen → am Handy ist das Lied in den Lieblingssongs.

## Update 25 – Jam: Privates verbergen, Übernehmen nur mit Nachfrage *(umgesetzt, Gerätetest offen)*

- [~] **Nicht im Jam teilen:** Was markiert ist, sehen andere im Jam nie – nicht in deiner Bibliothek, nicht zum Abspielen, nicht zum Übernehmen (auch Datei und Cover werden nicht ausgeliefert).
  - Ordner: Jam-Seite → „Nicht im Jam teilen“ → Ordner anhaken (gilt auch für Unterordner). Dort auch die Übersicht aller verborgenen Interpreten, Alben und Lieder mit „Wieder teilen“.
  - Lied: Drei-Punkte-Menü (Bibliothek, Kacheln, Player) → „Nicht im Jam teilen“. Interpret und Album: in ihrem Menü (gedrückt halten).
  - Eigene verborgene Lieder lassen sich im Jam auch nicht selbst abspielen oder einreihen (Hinweis „Nicht im Jam geteilt“).
  - Für „Meine Geräte“ (eigener PC) gilt das nicht – der sieht weiter alles.
- [~] **Übernehmen nur mit Nachfrage:** Schalter auf der Jam-Seite und im Pop-up „Jam beitreten / erstellen“.
  - An: Will jemand deine Lieder übernehmen, bekommst du „X möchte übernehmen – 12 Lieder von dir“ mit den ersten Titeln → Erlauben / Ablehnen. Gilt für den Besitzer der Lieder (Host oder Gast). Abspielen im Jam geht weiterhin.
  - Wird beim Starten bzw. Beitreten festgelegt und ist während des Jams gesperrt (Schloss, „Für diesen Jam festgelegt“).
  - Der andere sieht „Warte auf Freigabe von X …“; nach 3 Minuten ohne Antwort bricht es ab. Schon vorhandene Lieder werden gar nicht erst angefragt.
  - Ältere App-Versionen kennen die Anfrage nicht – von ihnen wird wie bisher direkt übernommen.
- Ehrliche Grenze: Das ist ein Schutz unter Freunden, keine Verschlüsselung. Wer ein Lied im Jam abspielt, bekommt es als Stream; eine absichtlich umgebaute App könnte das mitschneiden. Wirklich Privates deshalb mit „Nicht im Jam teilen“ verbergen.

**Test:** Ordner mit Aufnahmen anhaken → der andere sieht ihn in deiner Jam-Bibliothek nicht. Schalter „Übernehmen nur mit Nachfrage“ an, Jam starten → Schalter gesperrt. Der andere übernimmt ein Album → Dialog bei dir → Erlauben → lädt; Ablehnen → Meldung beim anderen.

## Update 24 – Lückenlos abspielen, Sanft ausklingen, weniger Text *(umgesetzt, Gerätetest offen)*

- [~] **Lückenlos abspielen** (früher „Stille überspringen“) viel vorsichtiger:
  - Als still gilt erst, was leiser als **−60 dB** ist (vorher −44 dB – dadurch wurden leise Intros wie bei Interstellar angeschnitten). Alle Lieder werden mit der neuen Schwelle automatisch neu gemessen.
  - Jede stumme Stelle am Anfang/Ende wird gekürzt, **ohne Mindestlänge**; Vorlauf bleibt 0,3 s (einstellbar). Streng ist nur, was als „still“ gilt.
  - Feineinstellung als Stufen: „Nur echte Stille“ / „Normal“ / „Mehr kürzen“, dazu Regler für Vorlauf und Hall, und ein Bild, was wegfällt. Genauer Wert in dB nur auf Wunsch.
  - Pro Lied: **„Anfang/Ende nicht kürzen“** im Drei-Punkte-Menü (Bibliothek, Kacheln, Player). Bleibt beim Umbenennen/Verschieben erhalten. Gilt ab dem nächsten Start des Liedes.
- [~] **Sanft ausklingen** (früher „Ausfaden“) im Player. Sleep-Timer und Ausklingen sehen jetzt gleich aus: große Anzeige („Stoppt in 45 Min.“ / „Leise über 1 Std.“), Regler, Schnellwahl, Erklärung hinter ⓘ.
- [~] **Weniger Erklärtext, mehr Bedienung** (neue Regel AI_RULES §5.1):
  - Neue gemeinsame Bausteine: `InfoButton` (ⓘ), `PageHeader(..., info = …)`, `SettingRow` (Symbol, Titel, ⓘ, Schalter).
  - Umgestellt: Optionen-Menü (kurze Untertitel, nur Zustände), Lückenlos, Schnell-Speichern, Developer Options, Einsortieren, Duplikate, Dateinamen übernehmen, Namen-Filter, Gesperrt, Papierkorb, Sicherung, App-Update, Profil, Meine Geräte, Musik herunterladen (Disclaimer jetzt im ⓘ), Jam, Lautstärke angleichen, Leer-Hinweise bei Playlists/Hörbüchern.
  - „Schnell-Speichern verschiebt“ hat jetzt einen Schalter statt Häkchen, wie alle anderen An/Aus-Optionen.
  - Korrigiert: Der Equalizer-Hinweis behauptete noch, die App habe kein Internet.
- Hinweis: Eine selbst eingestellte alte Schwelle setzt das Update einmalig auf −60 dB zurück. Vorlauf und Hall bleiben, wie du sie eingestellt hast.

**Test:** Interstellar-Soundtrack abspielen → Anfang bleibt. Optionen → Lückenlos ⚙ → Stufen antippen. Drei-Punkte-Menü eines Liedes → „Anfang/Ende nicht kürzen“. Player → Ausklingen. ⓘ auf mehreren Seiten antippen.

## Update 23 – Unterwegs mit Tailscale *(umgesetzt, Test offen)*

- [~] Tailscale (kostenlos für private Nutzung) verbindet PC und Handy über das Internet, als wären sie im selben Netz. Die App braucht keinen eigenen Server.
- [~] Handy und PC tauschen ihre Adressen beim Koppeln und bei jeder Abfrage aus, auch die Tailscale-Adresse (100.x.x.x). Ist das Handy nicht im selben Netz, versucht der PC die Tailscale-Adresse (mit längerer Wartezeit).
- [~] **Handy, Meine Geräte → „Unterwegs (Tailscale)“:** Status (an mit Adresse / installiert, aber aus / nicht eingerichtet), Anleitung, Knopf „Tailscale installieren“ bzw. „öffnen“.
- [~] **PC, Optionen → „Unterwegs (Tailscale)“:** Status, Anleitung, Download-Link. Oben steht „Verbunden … über Tailscale (unterwegs)“. Unterwegs fragt der PC etwas seltener nach (spart Daten).
- Einrichtung: Tailscale auf beiden installieren, mit demselben Konto anmelden, einschalten, einmal verbinden, während es an ist (z. B. noch zu Hause). Neu koppeln ist nicht nötig.
- Unterwegs streamt das Handy über mobile Daten: etwa 1 MB pro Minute Musik (MP3).

**Test:** Tailscale auf beiden an, einmal zu Hause verbinden. Dann am Handy WLAN aus (mobile Daten an): Der PC verbindet sich nach ein paar Sekunden wieder, oben steht „über Tailscale“.

## Update 22 – Musikplayer für Windows (PC-App) *(umgesetzt, Build und Test offen)*

Neues Programm im Ordner `desktop/` (Kotlin, Compose for Desktop). GitHub baut es auf einem Windows-Rechner mit und legt `Musikplayer-PC-1.x.msi` in denselben Release wie die APK. Schlägt nur die PC-App fehl, wird die Handy-App trotzdem veröffentlicht.

- [~] **Installieren:** MSI herunterladen und öffnen (ohne Admin-Rechte, Startmenü + Desktop-Verknüpfung). Einstellungen liegen in `%APPDATA%\Musikplayer`.
- [~] **Handy koppeln:** Knopf oben rechts zeigt QR-Code, Adresse und Code. Windows fragt beim ersten Mal nach dem Netzwerkzugriff → „Zulassen“. Mehrere Handys möglich, oben umschaltbar.
- [~] **Verbindung:** Findet das Handy über die zuletzt bekannte Adresse, die gespeicherten Adressen oder per Suche im Netz (auch nach IP-Wechsel). Status oben (grüner Punkt = verbunden).
- [~] **Läuft gerade:** großes Cover, Titel, Interpret, Album, Warteschlange (Klick = dorthin springen).
- [~] **Bibliothek:** alle Lieder vom Handy mit Suche (Titel, Interpret, Album) und Sortierung (Titel, Interpret, Album, Meistgehört, Neu), Alle abspielen / Zufällig. **Playlists** mit Hörbüchern.
- [~] **Abspielleiste:** Zufall, Zurück, Play/Pause, Weiter, Wiederholen (alle vier Modi), Fortschritt zum Spulen, **Ausgabe: Dieser PC / Handy**, Lautstärke am PC.
- [~] **Ausgabe am PC:** Spielt per Stream vom Handy über FFmpeg (MP3, M4A/AAC, FLAC, OGG, OPUS, WAV) auf der Windows-Standardausgabe. Stille-Schnitt vom Handy gilt auch hier.
- [~] **Updates:** eigener Update-Hinweis oben („Neue PC-Version …“), Optionen → App-Update. Lädt die MSI, installiert sie und startet die App neu.
- Bekannte Grenzen: Die MSI ist wegen FFmpeg und der eingebauten Java-Laufzeit ziemlich groß (grob 100 MB). Noch kein eigenes App-Symbol unter Windows. Bei ersten Builds sind Build-Fehler wahrscheinlich – bitte das Protokoll schicken.

**Test:** Update 21 und 22 hochladen → Release enthält APK und MSI. Handy-App aktualisieren, Meine Geräte → erreichbar an. MSI am PC installieren, Handy koppeln. Auf dem Handy etwas abspielen → PC zeigt es. Ausgabe → Dieser PC: Musik kommt aus dem PC, Handy pausiert. Ausgabe → Handy: geht an derselben Stelle weiter.

## Update 21 – Meine Geräte (Handy-Teil) *(umgesetzt, Test erst mit der PC-App aus Update 22)*

Wie Spotify Connect, aber ohne Konto und ohne Server. Kein Jam: keine Gruppe, nur deine eigenen, einmal gekoppelten Geräte.

- [~] **Optionen → Meine Geräte**: Schalter **„Für meine Geräte erreichbar“**. Ein kleiner Dienst mit Benachrichtigung hält das Handy im Hintergrund erreichbar, auch wenn die App zu ist, und startet nach einem Neustart des Handys wieder.
- [~] **Koppeln:** „PC koppeln“ scannt den QR-Code der PC-App. Ohne Kamera: „Code eingeben“ (Adresse + Code). Das Handy schickt dem PC dabei einen eigenen Schlüssel und seine Adressen. Entkoppeln über den Mülleimer.
- [~] **Für gekoppelte Geräte freigegeben:** Was gerade läuft (Lied, Position, Warteschlange, Zufall, Wiederholen), Steuerung (Play/Pause, Weiter, Zurück, Spulen, Springen, Liste abspielen), Bibliothek mit Playlists, Cover, Musik als Stream. Gesperrte Lieder bleiben verborgen.
- [~] **Ausgabe auf dem PC:** Das Handy pausiert seinen Player und merkt sich alles weiter, der PC spielt per Stream. Ist ein Lied zu Ende, schaltet das Handy weiter – Zufall, Wiederholen und „Nur dieses Lied“ gelten also wie gewohnt. Play/Pause am Handy (App, Benachrichtigung, Kopfhörer) steuert dann den PC.
  - Auswahl auch am Handy: Ausgabe-Knopf → „Meine Geräte“ → PC. Zurück: ein Handy-Ausgabegerät wählen.
  - Meldet sich der PC 15 Sekunden nicht, geht die Ausgabe pausiert zurück aufs Handy.
  - Im Jam geht die Ausgabe nicht auf den PC.
- [~] Akku-Hinweis mit Knöpfen „Akku-Optimierung aus“ und „App-Einstellungen“ (Xiaomi: Autostart erlauben).
- Technik: TCP-Port 47820 (Abfragen, Stream), UDP 47821 (der PC sucht das Handy im Netz), PC wartet beim Koppeln auf 47830. Zugriff nur mit dem Schlüssel aus der Kopplung.

## Fix – App-Update „Installation abgebrochen“ *(umgesetzt, Gerätetest offen)*

- [~] Auf Xiaomi/HyperOS brach die Installation nach „Quelle vertrauen“ ab. Ursache: Seit Update 17 lief das Update über eine PackageInstaller-Sitzung im Hintergrund, und die bricht Xiaomis Sicherheits-Installer ab.
- [~] Jetzt wie beim Haushaltsbuch (dort klappt es zuverlässig): Die App lädt die APK selbst (mit Fortschritt), gibt sie über einen FileProvider frei und öffnet den **normalen Android-Installer**. Dort einmal „Aktualisieren“ bestätigen, die App schließt sich kurz, die Daten bleiben.
- [x] Die Hintergrund-Installation ohne Nachfrage (Update 17) ist dafür entfernt.
- Die schon installierte Version hat den neuen Weg noch nicht: Diese eine Version einmal von Hand installieren (APK aus den GitHub-Releases herunterladen und öffnen). Ab dann geht es aus der App.
- Feste Signatur ist schon da (gleicher `debug.keystore` in jedem Build), wie im Haushaltsbuch verlangt.

## Update 20 – Jam-Reiter, Versionen 1.1, 1.2 … *(umgesetzt, Gerätetest offen)*

- [~] **Reiter unten neu:** Bibliothek · Playlists · Hörbücher · Jam · Optionen. Der Such-Reiter ist weg, die Suche steckt im Suchfeld oben in der Bibliothek (findet dasselbe).
  - Der Jam ist aus den Optionen in seinen eigenen Reiter gezogen. Pop-up und Jam-Leiste öffnen ihn direkt. Nochmal auf den Reiter tippen führt aus einer fremden Bibliothek zurück zur Jam-Übersicht.
- [~] **Versionsnummern:** statt 1.0.102 jetzt **1.1, 1.2, 1.3 …** – jeder Build auf GitHub zählt eins hoch. Der Build sucht dafür die letzte 1.x-Version unter den Releases.
  - Auf GitHub heißt der Release „Musikplayer 1.3“, die APK `Musikplayer-1.3.apk`. Der Tag lautet `v1.3-build.105`: Die Build-Nummer am Ende braucht Android für die Reihenfolge, und so finden auch die bisher installierten Versionen das Update.
  - In der App (Optionen → App-Update, Update-Dialog) steht nur „1.3“.

**Test:** Nach dem Build auf GitHub: Release heißt „Musikplayer 1.1“. In der App: Update-Dialog zeigt „Neue Version 1.1“, nach dem Installieren steht „Version 1.1“. Reiter unten prüfen, Jam-Pop-up öffnet den Jam-Reiter.

## Update 19 – Markieren, „Nur dieses Lied“, Cover-Suche, Playlist-Dialog *(umgesetzt, Gerätetest offen)*

- [~] **Markieren:** Ein Tipp auf Interpret oder Album in einer Liedzeile markiert nur noch die Zeile, statt zum Interpreten zu springen.
- [~] **Auswahl bleibt erhalten:** Zu Playlist, Löschen, Interpret zuordnen, Cover und Angleichen heben die Auswahl erst nach dem Bestätigen auf. „Abbrechen“ oder Zurück lässt sie stehen. Warteschlange, Als Nächstes und Sperren heben sie wie bisher sofort auf.
- [~] **Neuer Wiederholen-Modus „Nur dieses Lied“** (Symbol →|): Das Lied spielt zu Ende, dann hält der Player an. Play spielt danach das nächste Lied.
  - Reihenfolge beim Antippen: Aus → Liste wiederholen → Lied wiederholen → Nur dieses Lied → Aus. Eine kurze Meldung sagt, welcher Modus jetzt gilt.
  - Gilt wie die anderen Modi pro Bibliothek bzw. Playlist und wird im Jam angezeigt.
- [~] **Cover-Suche erweitert:**
  - Mehr Quellen gleichzeitig: iTunes (Alben und Lieder), Deezer (Alben, Lieder, Interpreten-Fotos), MusicBrainz / Cover Art Archive. Statt bis zu 50 jetzt mehrere hundert Treffer. Doppelte fallen weg, passende stehen vorn.
  - Früher suchte die App bei Liedern nur nach Alben – „Interpret + Liedtitel“ fand deshalb oft nichts. Jetzt wird auch nach Liedern gesucht.
  - **Seiten:** 9 Cover pro Seite, wischen oder ‹ ›, Anzeige „Seite x von y · n Treffer“. Größerer Dialog, mit Beschriftung unter jedem Cover.
  - Vorschläge zum Antippen (nur Interpret, Interpret + Album, nur Titel …) und Filter Alle / Cover / Interpreten-Fotos.
  - „Im Browser suchen“ öffnet die Google-Bildersuche.
- [~] **Zu Playlist hinzufügen:** Playlists, die die Lieder schon ganz enthalten, stehen oben, danach teilweise („2 von 5 schon drin“), danach die gewohnte Reihenfolge.
- [~] **Cover verschwand:** Gefunden. Hat man im Bearbeiten-Dialog gleichzeitig den Namen und das Cover geändert, wurde das Cover an den alten Dateipfad gehängt und war nach dem Speichern weg. Jetzt hängt es am neuen Pfad. Außerdem wird ein Cover für einen veralteten Pfad auf den aktuellen umgelenkt, und gleichzeitige Änderungen können sich nicht mehr gegenseitig überschreiben.
  - Falls es danach noch passiert: bitte sagen, was vorher gemacht wurde (Einsortieren, Umbenennen, Duplikate, Jam …).

**Test:** Lieder markieren → auf Interpret tippen (bleibt in der Liste). Zu Playlist → Abbrechen (Auswahl bleibt). Wiederholen viermal tippen → →| → Lied endet und stoppt. Cover ändern → wischen / Seitenanzeige / Vorschlag „Interpret“. Lied bearbeiten: Namen und Cover zusammen ändern → Cover bleibt.

## Update 18 – Musik herunterladen (legal) *(umgesetzt, Gerätetest offen)*

- [~] **Musik herunterladen** (Optionen → direkt über „Neue Lieder“, und als ⬇ oben auf der Seite „Neue Lieder“).
  - Die App lädt selbst nichts herunter. Sie öffnet die Seite im **Standard-Browser**.
  - **Geprüfte Seiten:** Jamendo, Free Music Archive, Internet Archive (Audio), Bandcamp, ccMixter, Musopen.
  - **Hinweis „Was ist okay – und was nicht?“** steht auf der Seite und erscheint noch einmal vor dem Freischalten der Websuche.
- [~] **Schalter „Nur geprüfte Seiten“** (Standard: an). Dann ist die freie Websuche gesperrt. Ausschalten nur nach Bestätigung des Hinweises; danach gibt es ein Suchfeld (öffnet die Suche im Browser).
  - Ehrlich gesagt: Der Schalter sperrt nur, was die App öffnet. Im Browser selbst kann man weiterhin überall hin.
- [~] **Torrents** über eine Torrent-App. Ist eine installiert, gibt es „<App> öffnen“. Sonst schlägt die App **LibreTorrent** vor (kostenlos, Open Source, ohne Werbung; Play Store, auch auf F-Droid). Legale Torrents gibt es z. B. beim Internet Archive.
- [~] **Neue Downloads finden:** Kommst du zur App zurück, sucht sie im Download-Ordner (mit Unterordnern) nach neuen Audiodateien, meldet sie Android und zeigt „X neue Lieder heruntergeladen – siehe Neue Lieder“. Beim allerersten Start merkt sie sich nur den Zeitpunkt.
  - Bekannte Grenze: Lädt eine Torrent-App noch, kann ein halb fertiges Lied schon einmal gemeldet werden und nach dem Fertigwerden noch einmal.

**Test:** Optionen → Musik herunterladen → Jamendo → ein Lied herunterladen → zurück zur App → Meldung erscheint → Neue Lieder zeigt das Lied. Schalter ausschalten → Hinweis → Suchfeld erscheint. Ohne Torrent-App: „LibreTorrent installieren“ öffnet den Play Store.

## Update 17 – Kompakter Sortier-Knopf, Update ohne Nachfrage *(umgesetzt, Gerätetest offen)*

- [~] **Sortier-Knopf** überall nur noch als ⇅ mit Aufklapp-Pfeil, ohne Text. Das spart Platz, die Anzahl in der Bibliothek passt wieder.
  - Aufgeklappt hat jede Möglichkeit ein Symbol: 🎧 Meistgehört, A↓ Name/Titel, 👤 Interpret, 📅 Hinzugefügt, ⏱ Länge, ≡ Meiste Lieder bzw. Anzahl.
  - Die gewählte Möglichkeit ist markiert und zeigt ihre Richtung **↑/↓**.
  - Nochmal antippen dreht die Richtung um. Das Menü **bleibt dabei offen** und schließt sich erst beim Tippen daneben.
  - „Name A–Z“ und „Name Z–A“ sind jetzt **eine** Möglichkeit „Name“ mit Richtung. Das gilt für Interpreten, Alben, Playlists, Hörbücher und die Jam-Bibliothek.
  - In der Bibliothek geht es reihum: natürliche Richtung → umgekehrt → aus.
  - Auch Ordner, Neue Lieder und die geöffnete Playlist haben jetzt Symbole und das offene Menü.
  - Hinweis: Weil die Möglichkeiten neu zusammengefasst sind, startet die gemerkte Sortierung dieser Ansichten einmal neu mit „Meistgehört“.
- [ ] ~~**App-Update ohne Android-Nachfrage**~~ – wieder entfernt, siehe „Fix – App-Update“ (brach auf Xiaomi ab). Früher: Hat die App ihre Version selbst installiert, aktualisiert sie sich nach „Installieren“ ohne weitere Abfrage. Beim ersten In-App-Update fragt Android noch einmal. Ob Xiaomi seinen eigenen Scan trotzdem zeigt, entscheidet das Handy. Er lässt sich unter Einstellungen → Apps → System-App-Einstellungen → Sicherheit → Sicherheitsscan → „Vor Installation durchsuchen“ abschalten.

## Update 16 – Feste Leisten, Herz-Filter, Kachel-Bibliothek, Design *(umgesetzt, Gerätetest offen)*

- [~] **Feste Werkzeugleiste**, überall gleich (Bibliothek, Interpreten, Alben, Playlists, Hörbücher, Jam-Bibliothek):
  - Sie steht über der Liste statt in ihr und bleibt beim Scrollen, Filtern und beim Wechsel zwischen Kachel und Liste an derselben Stelle.
  - Links die Anzahl (immer einzeilig), rechts die Symbole, ganz rechts die Sortierung.
  - Der Sortier-Knopf hat eine feste Breite, damit sich beim Umsortieren nichts verschiebt.
- [~] Das Wort „Sortierung“ entfällt überall. Das Symbol ⇅ zeigt es, daneben steht nur die Art, zum Beispiel „Hinzugefügt ↓“.
- [~] **Interpreten:**
  - Der Shuffle-Knopf, der nur bei aktivem Stern auftauchte und die Leiste verschob, ist entfernt.
  - Der Stern bleibt jetzt auch bei Buchstabe ohne Treffer sichtbar. Vorher verschwand er mit der Liste. Statt der leeren Liste steht dann „Keine Favoriten-Interpreten mit „X““.
- [~] **Bibliothek**, gleicher Aufbau wie Interpreten:
  - **Herz-Filter** (nur Lieblingssongs).
  - ▶ **der Reihe nach abspielen** und ⤮ **zufällig abspielen**, jetzt klar als zwei Knöpfe.
  - **Kachel- oder Listenansicht** (Cover, Titel, Interpret), wird gemerkt.
- [~] **Design** (Optionen → Design):
  - **Hell / Dunkel / Wie System**.
  - **Farbvorlagen** mit Vorschau zum Antippen: Musikplayer (Standard, warmes Dunkel mit Orange), Ozean, Wald, Beere, Lavendel, Sonnenuntergang, Graphit, Mitternacht (reines Schwarz), ab Android 12 auch die Systemfarben. Die Wahl wirkt sofort.
  - Das bisherige fast schwarze Dunkel kam von den Systemfarben. Neuer Standard ist die Vorlage „Musikplayer“.
- [~] **Profilbild drehen** (↻, jeweils um 90°).
- Vorlagen aus dem Internet laden ist nicht eingebaut. Die App bringt ihre Vorlagen mit, weitere lassen sich leicht ergänzen.

## Update 15 – Sicherung für eine Neuinstallation *(umgesetzt, Gerätetest offen)*

- [~] **Automatische Sicherung**: Die App sichert ihre Daten in den Ordner `Musikplayer-Sicherung` im Handyspeicher. Der bleibt beim Deinstallieren erhalten.
  - Gesichert werden Playlists, Hörbücher, Lieblingssongs, Wiedergabezahlen, Interpreten- und Album-Zuordnungen, eigene Cover, Sperrliste, Sortierungen, Einstellungen und Profil.
  - Das passiert nach Änderungen im Hintergrund (höchstens alle 10 Minuten) und beim Verlassen der App. Die letzten 5 Sicherungen bleiben, jede ist eine ZIP-Datei.
- [~] **Neuinstallation:** Beim ersten Start fragt die App „Sicherung gefunden – wiederherstellen?“.
  - „Wiederherstellen“ richtet alles wie vorher ein und startet die App neu.
  - „Neu anfangen“ ignoriert die Sicherung.
  - Solange die Frage nicht beantwortet ist, wird nicht automatisch gesichert. So kann ein leerer Neustart keine alten Sicherungen verdrängen.
- [~] **Optionen → Sicherung** (ganz unten): Erklärung, „Automatisch sichern“ an/aus, **„Jetzt sichern“**, Liste der Sicherungen mit „Wiederherstellen“, „Alle Sicherungen löschen“. Vor einem Wiederherstellen wird der aktuelle Stand selbst noch gesichert.
- [~] **Papierkorb** liegt jetzt ebenfalls im Sicherungsordner (`Musikplayer-Sicherung/Papierkorb`, auf SD-Karten im gleichen Ordner dort) und übersteht damit ein Neuinstallieren. Er ist weiterhin für andere Musik-Apps unsichtbar. Einträge, deren Datei fehlt, räumt die App still weg.
- Voraussetzung: Die Musikdateien liegen nach der Neuinstallation an denselben Stellen. Die Zuordnungen hängen an den Dateipfaden.

## Update 14 – Sortierung merken, App-Update aus GitHub, Build-Fix *(umgesetzt, Gerätetest offen)*

- [~] **Build-Fehler behoben:** In der neuen Warteschlange wurde die Zieh-Funktion falsch aufgerufen (Kotlin-Fehler `detectDragGesturesAfterLongPress`).
- [~] **Sortierung wird gemerkt**, auch nach einem Neustart: Interpreten, Alben, Playlists, Hörbücher, geöffnete Playlist, Ordner, Neue Lieder und jeder Reiter der Jam-Bibliothek. Die Bibliothek merkte sich die Sortierung schon vorher.
- [~] **App-Update direkt aus der App:**
  - Beim Start sucht die App im Hintergrund in den GitHub-Releases nach einer neueren Version. Das lässt sich in Optionen → App-Update abschalten.
  - Gibt es eine, erscheint „Update bereit“ mit den Neuerungen und „Installieren“ / „Später“.
  - „Installieren“ lädt die APK mit Fortschrittsanzeige. Danach zeigt Android seine Bestätigung, deine Daten bleiben erhalten.
  - Beim ersten Mal fragt Android, ob die App Updates installieren darf.
  - Optionen → App-Update zeigt die installierte Version und hat „Jetzt suchen“.
- [~] **Versionsnummer:** Der Workflow gibt jeder APK die fortlaufende Build-Nummer mit (Version 1.0.<Nummer>) und trägt das Repository ein. Daran erkennt die App, ob ein Release neuer ist.
- [~] Workflow: `actions/checkout` und `actions/setup-java` auf v5 (behebt die Deprecation-Warnungen).
- Voraussetzungen und Grenzen:
  - Das Repository muss öffentlich sein, sonst liefert GitHub ohne Anmeldung keine Releases.
  - Die APK muss weiter mit der festen `debug.keystore` signiert sein. Das ist schon so.
  - Erst Versionen ab diesem Update kennen ihre Nummer. Die jetzt installierte Version zeigt das erste neue Release deshalb sicher als Update an.

## Update 13 – Einheitliche Bibliothek, gemeinsame Suche, Jam-Bibliothek mit Sortierung *(umgesetzt, Gerätetest offen)*

- [~] **Bibliothek mit drei Reitern:** Bibliothek · Interpreten · **Alben** (neu). Der orange Umschalter zeigt den aktiven Reiter. Alben haben Suche, Buchstabenleiste, Kachel/Liste und Sortierung (Meistgehört, Name, Interpret, Meiste Lieder, Zuletzt hinzugefügt). Tippen öffnet das Album, Zurück führt an dieselbe Stelle in „Alben“.
- [~] **Eine Suche für alles:** Das Suchfeld oben in der Bibliothek zeigt genau dasselbe wie der Such-Reiter, mit Vorschlägen, Interpreten, Alben, Playlists, Hörbüchern und Titeln. Zurück führt wieder zur Suche. Album-Treffer öffnen jetzt direkt das Album statt nur den Interpreten.
- [~] **Gleicher Aufbau in allen Reitern** (Interpreten, Alben, Playlists, Hörbücher):
  1. Suchfeld über die ganze Breite.
  2. Oranger Knopf: der Umschalter bzw. „+ Neue Playlist“ / „+ Neues Hörbuch / Podcast“.
  3. Buchstabenleiste (Buchstaben ohne Treffer ausgegraut).
  4. Zeile mit Anzahl · Stern (nur Interpreten) · Kachel/Liste · Sortierung.
- [~] Die Lupe bei Playlists und Hörbüchern entfällt. Dort sucht das Feld nur in Playlists bzw. nur in Hörbüchern.
- [~] **Standard-Sortierung „Meistgehört“** bei Interpreten, Alben, Playlists und Hörbüchern.
- [~] **Jam – Bibliothek der anderen:**
  - Die Scroll-Position bleibt erhalten: Album, Interpret oder Playlist öffnen, Zurück (oben links oder Handy-Taste), und man ist wieder genau dort. Jeder Reiter merkt sich seine Stelle, auch die Jam-Seite selbst.
  - Buchstabenleiste wie in der eigenen Bibliothek.
  - Sortierung: „Meistgehört von <Name>“ (Standard), Name, Interpret, Länge, Zuletzt hinzugefügt bzw. Meiste Lieder.
  - Die Wiedergabezahlen des anderen werden angezeigt („12× gehört“), nur zum Entdecken. Beim Übernehmen kommen sie nicht mit.
- Kleinigkeit: Der Leertext bei Playlists sprach von Hörbüchern, das ist korrigiert.
- [x] Such-Reiter durch Jam-Reiter ersetzt → siehe Update 20.

## Update 12 – Jam-Feinschliff nach dem ersten Test *(umgesetzt, Gerätetest offen)*

- [~] **Unterbrechung (Anruf, Video in einer anderen App):** Ist die Musik an der Ausgabe dadurch angehalten, zeigen alle „Pause“, und jeder kann sie mit Play wieder starten. Der Player wird dabei neu angestoßen. Das gilt auch ohne Jam. Solange ein Anruf läuft, gibt Android den Ton nicht frei.
- [~] **Nach dem Rauswerfen:** Will jemand wieder beitreten, bekommt der Host eine Anfrage („Beitreten lassen“ / „Ablehnen“). Alle anderen treten weiterhin ohne Bestätigung bei.
- [~] **Bearbeiten im Jam gesperrt**, für alle im Jam (Host und Gäste):
  - Gesperrt sind: Datei bearbeiten, Interpret zuordnen, Cover ändern, Lautstärke angleichen, Sperren, Löschen, Dateinamen übernehmen (oranger Speichern-Knopf), Album umbenennen, Interpreten-, Playlist- und Lied-Cover, Papierkorb wiederherstellen oder löschen.
  - Ebenso die Werkzeuge in den Optionen: Interpreten & Ordner, Einsortieren, Dateinamen übernehmen, Duplikate, Aufräumen, Namen-Filter.
  - Im großen Player und in der Mini-Leiste sind die Knöpfe herausgenommen. In Menüs und der Mehrfachauswahl sind die Punkte ausgeblendet, das Sperren-Schnellsymbol in den Liedzeilen ist ausgegraut.
  - Zusätzlich sperrt das ViewModel alle diese Funktionen zentral.
  - Erlaubt bleiben: Hören, Herz, Playlists, Warteschlange, Übernehmen.
- [~] **Developer Options → „Allow editing in Jam“** (Standard aus). Wirkt nur, wenn **alle** im Jam es eingeschaltet haben.
- [~] **Warteschlange neu**, überall gleich, nicht nur im Jam:
  - Jede Zeile zeigt Cover, Titel und Interpret · Album · Länge.
  - Gedrückt halten und schieben ändert die Reihenfolge, wie in Playlists. Tippen springt zum Lied.
  - Drei-Punkte-Menü: „Jetzt abspielen“, „Aus der Warteschlange entfernen“, im Jam zusätzlich „Übernehmen“ (schon vor dem Hören).
  - Pfeile und Kreuz entfallen. Eingereihte Lieder sind mit ● markiert.
  - Im Jam steht dabei „eingereiht von …“, und Gäste können die Warteschlange genauso sortieren und bearbeiten.
- [~] **Wer hat es eingereiht:** Jedes Jam-Lied merkt sich, wer es gestartet oder eingereiht hat. Bisher stand dort immer der Besitzer der Datei.
- [~] **Sleep-Timer und Sanft ausklingen** gelten im Jam für die gemeinsame Ausgabe, egal wer sie startet. Die Restzeit steht auf der Jam-Seite.
- [~] **Lautstärke:** bestimmt das Gerät, das abspielt (wie bei Spotify). Es gibt keine Änderung, so ist es gewollt.
- [~] **Hörbücher** haben in der Bibliothek der anderen einen eigenen Reiter und lassen sich übernehmen (als Hörbuch-Liste).
- [~] **Profil** (Optionen → Profil): eigener Name (Vorgabe Gerätename) und Profilbild. Andere sehen beides im Pop-up, in der Mitgliederliste und bei „eingereiht von“.
- [~] **Vollsperre auch im Jam:**
  - Gesperrte Lieder (orange und rot) teilt kein Handy, sie lassen sich weder sehen noch laden noch streamen.
  - Was man selbst voll gesperrt hat (rot, also Interpreten oder dieselben Lieder), sieht man auch in der Bibliothek der anderen nicht.
- Shuffle im Jam: Gemischt wird die Liste (Playlist, Album …), von Hand eingereihte Lieder (●) bleiben in ihrer Reihenfolge vorne, wie bei Spotify. Werden fast nur einzelne Lieder eingereiht, ändert Shuffle deshalb kaum etwas.

## Update 11 – Lautstärke angleichen (Normalisieren) *(umgesetzt, Gerätetest offen)*

- [~] Neue Aktion „Lautstärke angleichen …“ (orange). Sie steht überall gleich zur Verfügung: im Aktionsmenü jedes Liedes (Bibliothek, Interpret, Album, Playlist, Suche usw.), im großen Player und in der Mehrfachauswahl.
- [~] Messung über das ganze Lied nach EBU R128 (LUFS), Ziel −14 LUFS wie bei Spotify und YouTube. Gleichmäßige Änderung, kein Kompressor, mit Schutz vor Übersteuern (Spitze höchstens −1 dBFS).
- [~] Ein Lied: Erst wird gemessen und angezeigt (zum Beispiel „Gemessen −8,3 LUFS – zu laut, Änderung −6,0 dB“), dann bestätigst du. Mehrere Lieder laufen im Hintergrund, mit Fortschrittsleiste.
- [~] MP3: verlustfrei in der Datei (mp3gain-Verfahren, 1,5-dB-Schritte), exakt umkehrbar.
- [~] WAV: in der Datei umgerechnet.
- [~] Andere Formate: Angleichen beim Abspielen, die Datei bleibt unverändert. Leiser über die Player-Lautstärke, lauter über Androids LoudnessEnhancer. Der Sleep-Timer berücksichtigt das beim Ausblenden.
- [~] „Original wiederherstellen“ im selben Dialog.
- [~] **Vorhören:** Im Dialog wechselst du zwischen „Original“ und „Angeglichen“. Das Lied läuft an derselben Stelle weiter, nur die Lautstärke wechselt. Läuft das Lied noch nicht, wird es als Nächstes eingeschoben und ab einem Drittel gestartet, die Warteschlange bleibt. Die Datei ändert sich erst mit „Angleichen“. Beim Schließen des Dialogs gilt wieder die normale Lautstärke.
- [~] Die Datei wird sicher ersetzt: erst eine Kopie schreiben, dann tauschen. Bei einem Fehler bleibt das Original unberührt. Danach wird die Stille-Erkennung des Liedes neu gemessen.
- Lieder anderer im Jam lassen sich nicht angleichen, weil sie nicht bearbeitet werden dürfen.

**Auf dem Gerät zu prüfen**
1. Ein deutlich zu lautes und ein zu leises MP3 angleichen. Danach sollen beide ähnlich laut sein, auch in einem anderen Player.
2. „Original wiederherstellen“ → die Lautstärke ist wieder wie vorher.
3. Eine M4A oder FLAC angleichen → beim Abspielen in der App angepasst, die Datei bleibt unverändert.

## Bugfix – Shuffle aus stellt die Listen-Reihenfolge wieder her *(umgesetzt, Gerätetest offen)*

- [~] Fehler: Wurde ein Lied aus der Mitte einer Liste mit Shuffle gestartet, blieb nach „Shuffle aus“ die gemischte Reihenfolge stehen. Beim ersten Lied der Liste ging es, deshalb klappte es nur manchmal.
- [~] Jetzt gilt nach „Shuffle aus“ wieder die Reihenfolge der Liste, ausgehend vom laufenden Lied: weiter = das Lied, das in der Liste danach kommt, zurück = das davor.
- [~] „Shuffle an“ mischt alle übrigen Lieder neu, auch die, die in der Liste vor dem laufenden standen.
- [~] Eingereihte Lieder („Als Nächstes“) bleiben in beiden Fällen direkt hinter dem laufenden Lied.
- [~] Die Regel gilt überall gleich: Mini-Leiste, großer Player und Shuffle-Knöpfe auf Listen- und Playlist-Seiten.

## Update 08 – Jam, Teil A: Bibliotheken teilen *(umgesetzt, Gerätetest offen)*

- [~] Andere Handys mit der App im selben WLAN werden automatisch gefunden. Das geht nur, solange die App offen ist.
- [~] Pop-up überall in der App:
  - Ist jemand in der Nähe → „Jam erstellen“.
  - Hat jemand einen Jam gestartet → „Jam beitreten“.
- [~] **Beitreten ohne Bestätigung:** Jeder im WLAN kann einem laufenden Jam beitreten.
- [~] Der Host sieht auf der Jam-Seite, wer im Jam ist und wer sonst im WLAN ist. Er kann Leute entfernen, die dann diesem Jam nicht wieder beitreten können. Ein neuer Jam beginnt frisch.
- [~] Schalter „Im WLAN sichtbar“ (Reiter Jam).
- [~] Die Bibliothek jedes anderen Mitglieds ansehen: Lieder, Alben, Interpreten, Playlists und Hörbücher, mit Suche und Covern.
- [~] **Komplett übernehmen** (Lied, Album, Interpret, Playlist, auch direkt aus dem Player):
  - Die Dateien kommen gleich an den richtigen Ort: `Music/<Interpret>/<Album>/`, ohne Album nach `Music/<Interpret>/`.
  - Interpret, Album, eigenes Cover und Playlist werden mit übernommen.
  - Lieblingssongs des anderen werden zu „Lieblingssongs von <Name>“.
  - Die Lieder stehen danach zusätzlich in „Neue Lieder“, sind dort aber schon fertig einsortiert.
- [~] Duplikate werden vorher erkannt: grüner Haken, nicht doppelt geladen, Playlists verweisen auf das eigene Exemplar.
- [~] Lieder anderer lassen sich im Jam nur anhören und übernehmen, nicht bearbeiten oder löschen.

## Update 09 – Jam, Teil B: gemeinsam hören *(umgesetzt, Gerätetest offen)*

- [~] **Eine gemeinsame Ausgabe** für den ganzen Jam: Wählbar sind alle verbundenen Ausgabegeräte aller Mitglieder, also das Handy des Hosts oder seine Bluetooth-Box, das Handy eines Gasts oder dessen Box. Jeder darf wählen.
- [~] Beim Wechsel auf ein anderes Handy zieht die Wiedergabe mit Warteschlange (bis 300 Lieder), Stelle und Play/Pause dorthin um, am alten Gerät wird gestoppt.
- [~] Alle anderen Handys sind Fernbedienung: Der Player zeigt, was an der Ausgabe läuft, und alle Tasten, Gesten und Menüs wirken dort.
- [~] Jeder kann Lieder, Alben und Playlists starten oder einreihen, aus der eigenen Bibliothek oder der der anderen. Lieder, die das abspielende Handy nicht hat, werden im WLAN gestreamt.
- [~] Ausgabe-Knopf im großen Player: Warteschlange öffnen, dann rechts oben. Er funktioniert auch ohne Jam, dann für die Geräte des eigenen Handys.
- [~] Verlässt das abspielende Mitglied den Jam (oder wird entfernt), geht die Ausgabe zurück ans Host-Handy.
- Bekannte Grenzen:
  - Beim Ausgabe-Wechsel entsteht eine kurze Pause.
  - Lieder eines Mitglieds, das den Jam verlässt, werden übersprungen.
  - Dateien von außen („Öffnen mit“) lassen sich während eines Jams nicht abspielen.

## Update 10 – Papierkorb *(umgesetzt, Gerätetest offen)*

- [~] Alles, was die App löscht (einzelne Lieder, Mehrfachauswahl, Duplikate, Aufräumen), kommt in den Papierkorb statt sofort weg.
- [~] Nach 30 Tagen wird endgültig gelöscht. Das passiert beim Start der App.
- [~] Optionen → Papierkorb:
  - Antippen spielt das Lied (wie überall), langes Drücken startet die Mehrfachauswahl.
  - Wiederherstellen geht einzeln, mehrfach oder komplett, endgültig löschen geht einzeln, mehrfach oder als „Leeren“.
- [~] Wiederherstellen an den alten Ort: Playlists, Favoriten, Interpret, Album, Cover und Wiedergabezähler sind wieder da. Ist der alte Name belegt, kommt „(2)“ dazu und alles wird umgestellt.
- [~] Direkt nach dem Löschen gibt es „Rückgängig“ in der Meldung. Im Player steht bei Papierkorb-Liedern „Im Papierkorb · Wiederherstellen“.
- Die Dateien liegen im App-Ordner auf demselben Speicher (SD-Karte bleibt SD-Karte) und erscheinen nicht in anderen Musik-Apps. Achtung: Wird die App deinstalliert, ist auch der Papierkorb weg.

**Auf dem Gerät zu prüfen (Handy + Tablet)**
1. Tablet öffnet die App → Pop-up „Jam beitreten“, sobald das Handy einen Jam erstellt hat → Beitritt ohne Bestätigung.
2. Handy hat die Bluetooth-Box verbunden. Das Tablet startet ein Lied → es läuft auf der Box.
3. Ausgabe auf „Dieses Handy“ bzw. „Handy von Tablet“ wechseln → die Musik zieht um und läuft an derselben Stelle weiter.
4. Tablet: Bibliothek des Handys → Album übernehmen → liegt danach unter `Music/<Interpret>/<Album>`, mit Cover und richtigem Interpreten.
5. Host entfernt das Tablet → das Tablet bekommt eine Meldung und kann nicht wieder beitreten.
6. Ein Lied löschen → Rückgängig. Ein Lied löschen → Optionen → Papierkorb → antippen (spielt) → Wiederherstellen → wieder in Bibliothek und Playlists.

## Irgendwann – Eigener kleiner Musik-Server *(nur Idee, nicht geplant)*

Eine gemeinsame Bibliothek statt zwei Kopien: Lieder, Playlists und Ordnung liegen an einer Stelle, Handy und PC greifen darauf zu.

- **Nicht GitHub:** Ein Repository soll unter 1 GB bleiben (dringend unter 5 GB), Dateien über 100 MB sind gesperrt, das kostenlose LFS-Kontingent reicht für 10–20 GB Musik nicht.
- **Nicht der PC als Server:** Er müsste dauerhaft laufen – unerwünscht.
- **Später denkbar:** Ein kleiner Mini-PC/NAS zu Hause als Server (ständig an, sparsam). Die PC-App-Teile (Musikordner, Klang-ID, Abgleich, Streaming) laufen dort, Handy und PC hören von dort, unterwegs über Tailscale.
- **Zwischenlösung ohne Server:** Syncthing – umgesetzt in Update 47 (Optionen › Abgleich & Sync). Playlists gehen als .m3u8-Dateien mit.

## Später – Download-Funktion

- [x] Legale Downloads über geprüfte Seiten und Torrent-App → siehe Update 18.
- [ ] Download von YouTube als MP3/WAV. **Bewusst nicht gebaut.**
  - Das Herunterladen von YouTube verstößt gegen die YouTube-Nutzungsbedingungen. In Deutschland hat das LG Hamburg 2021 entschieden, dass ein YouTube-Downloader eine wirksame technische Schutzmaßnahme umgeht (§ 95a UrhG).
  - Technik: Für MP3 braucht es einen eigenen Encoder (FFmpeg/LAME), der die APK vergrößert. WAV ginge ohne.
  - Für Musik aus dem Jam ist die Download-Liste schon gelöst: Übernommene Lieder landen in „Neue Lieder“.

---

## Bereits vorhanden (Basis bis Update 06)

Siehe [README.md](README.md): Wiedergabe mit Equalizer, Sleep-Timer und Ausfaden, Bibliothek mit Interpreten, Alben, Playlists und Hörbüchern, Suche, Sperrliste mit zwei Stufen, Neue Lieder, Namensbereinigung, Umbenennen und Einsortieren, Lückenlos abspielen, Duplikate, Cover-Suche, Android Auto.
