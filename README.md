# Rolofy

Rolofy (früher „Musikplayer“) ist ein werbefreier Android-Musikplayer für Lieder, die auf dem Handy oder der SD-Karte liegen. Er sieht aus und bedient sich ähnlich wie Spotify, braucht aber kein Konto und kein Internet. Nur die Cover-Suche greift auf das Netz zu, der Jam nur auf das eigene WLAN.

Gebaut mit Kotlin, Jetpack Compose und Media3. Die APK baut GitHub Actions.

## Was die App besonders macht

Die App ist nicht nur ein Player, sondern auch ein Aufräumwerkzeug für eine unordentliche lokale Sammlung. Sie erkennt, was in den Dateien steckt, und hilft dir beim Ordnen.

- Namen, Interpreten, Alben und Duplikate werden erkannt und bereinigt.
- Dateien lassen sich auf Wunsch umbenennen und in Interpreten-Ordner einsortieren.
- Stille am Anfang und Ende eines Liedes wird übersprungen, ohne die Datei zu verändern.
- Wiedergabe, Listen und Bedienung sind in der ganzen App gleich.

## Wiedergabe

- **Warteschlange:** zeigt Cover, Titel, Interpret, Album und Länge. Gedrückt halten und schieben sortiert um, das Drei-Punkte-Menü bietet „Jetzt abspielen“ und „Entfernen“.
- **Ausgabegerät wählen:** Im großen Player bei der Warteschlange rechts oben. Angezeigt werden nur verbundene Geräte (Handy, Bluetooth, Kopfhörer, USB). „Automatisch“ überlässt Android die Wahl.

- Hintergrundwiedergabe mit Benachrichtigung, Warteschlange, Shuffle, Wiederholen (aus, Liste, Lied, **nur dieses Lied** →| – danach Stopp).
- Vollbild-Player mit drehender Schallplatte, echtem Equalizer und Wischen für nächstes und voriges Lied.
- Der Equalizer zeigt das Spektrum der gespielten Musik. Dafür verlangt Android die Berechtigung „Audio aufnehmen“. Das Mikrofon wird nicht abgehört, ohne die Berechtigung läuft eine Animation.
- Mini-Leiste, Android Auto (Alle Titel, Interpreten, Playlists) und Cover in der Auto-Anzeige.
- **Sleep-Timer:** stoppt nach X Minuten und blendet die letzten 20 Sekunden immer aus.
- **Sanft ausklingen** (früher „Ausfaden“): getrennt davon. Die Lautstärke sinkt linear über 5 Minuten bis 8 Stunden auf null, auch über Liedwechsel hinweg. Die Zeit läuft nur, solange Musik spielt.

## Als Standard-Musikplayer

- **Öffnen mit:** Tippst du im Dateimanager, in den Downloads oder in einem Messenger auf eine Audio-Datei (MP3, FLAC, WAV, M4A, AAC, OGG, OPUS), bietet Android den Musikplayer an. Mit „Immer“ öffnen solche Dateien künftig direkt hier.
- **Nur dieses eine Lied:** Eine von außen geöffnete Datei spielt allein, ohne Ordner-Warteschlange. Liegt sie in deiner Bibliothek, hast du alle Aktionen wie Herz und Playlist. Sonst wird sie nur abgespielt und nirgends gespeichert („Nicht in deiner Bibliothek“). Titel, Interpret und Cover kommen dann aus der Datei.
- **Fortsetzen:** Die Play-Taste an Kopfhörer, Bluetooth oder im Auto startet das zuletzt gespielte Lied an der gemerkten Stelle, auch wenn die App gerade nicht läuft.
- Android selbst hat keinen eigenen Schalter „Standard-Musik-App“ wie beim Browser. Die bevorzugte App wird über „Öffnen mit → Immer“ festgelegt. Manche Hersteller bieten zusätzliche Auswahlmöglichkeiten.

## Musik herunterladen

- **Optionen → Musik herunterladen** (oder ⬇ auf der Seite „Neue Lieder“) öffnet geprüfte, legale Seiten im Standard-Browser: Jamendo, Free Music Archive, Internet Archive, Bandcamp, ccMixter, Musopen.
- **Nur geprüfte Seiten** (Standard: an) sperrt die freie Websuche. Wer sie freischaltet, bestätigt vorher den Hinweis, was erlaubt ist und was nicht.
- **Torrents** öffnet eine Torrent-App. Ist keine installiert, schlägt die App LibreTorrent vor (kostenlos, Open Source).
- Heruntergeladenes landet im Download-Ordner. Beim Zurückkehren findet die App neue Lieder und zeigt sie unter **Neue Lieder**.

## Rolofy für Windows

- Im selben Release wie die APK liegt `Rolofy-PC-1.x.msi`. Herunterladen, öffnen, fertig (keine Admin-Rechte nötig).
- Oben rechts **Handy koppeln** → auf dem Handy unter Optionen → Meine Geräte → „PC koppeln“ den QR-Code scannen.
- Danach: sehen, was auf dem Handy läuft, steuern, Bibliothek und Playlists durchsuchen, **Ausgabe: Dieser PC / Handy** umschalten.
- **Großer Player:** klappt beim Klick auf die untere Leiste auf (⌄ klappt zu) – Cover bzw. Schallplatte, Herz, Equalizer-Welle am Fortschritt, große Steuerung, Ausgabe, Lautstärke, Warteschlange. Darunter beim Scrollen Empfehlungen.
- **Design:** Optionen › Design – wie Windows / hell / dunkel und dieselben Farbvorlagen wie am Handy.
- **Abgleich:** Reiter „Abgleich“ → Musikordner am PC wählen (jedes Laufwerk) → „Mit Handy abgleichen“. Neue Lieder vom PC kommen aufs Handy, neue vom Handy in den Ordner. Gelöscht wird nie. Auch vom Handy aus startbar (Meine Geräte → Abgleichen).
- **Klang-Erkennung beim Abgleich:** 4 Stufen – gleiche Datei (Ton-Schlüssel), früherer Name, gleicher Klang (Klang-Fingerabdruck, offline), Name und Länge. Unsicheres kommt unter „Vielleicht schon da“ (du entscheidest), bessere Angaben werden zum Übernehmen vorgeschlagen. Details: ROADMAP, Update 32.
- Gebaut wird die PC-App aus dem Ordner `desktop/` (Kotlin, Compose for Desktop, FFmpeg zum Abspielen).

## Meine Geräte (Musik vom Handy am PC)

- **Optionen → Meine Geräte**: „Für meine Geräte erreichbar“ einschalten, dann **PC koppeln** (QR-Code der PC-App scannen, oder Adresse + Code eingeben).
- Der PC sieht, was auf dem Handy läuft, kann es steuern und die Bibliothek durchsuchen. Mit **Ausgabe** wechselst du zwischen Handy und PC; die Musik wird vom Handy gestreamt.
- Das Handy muss an sein, die App aber nicht offen (Benachrichtigung „Für meine Geräte erreichbar“). PC und Handy müssen im selben Netz sein (Kabel und WLAN am selben Router geht).
- **Unterwegs:** Mit Tailscale (kostenlos) auf Handy und PC geht es auch, wenn beide nicht im selben Netz sind. Anleitung unter Meine Geräte bzw. in den Optionen der PC-App.

## Jam (zusammen hören im WLAN)

Im eigenen Reiter **Jam** unten, oder über das Pop-up, sobald jemand mit der App im selben WLAN ist.

- **Jam erstellen oder beitreten** wie bei Spotify. Jeder im WLAN kann einem Jam ohne Bestätigung beitreten. Der Host sieht, wer dabei ist (und wer sonst noch im WLAN ist), und kann Leute wieder entfernen.
- **Eine gemeinsame Ausgabe:** Gespielt wird an genau einer Stelle, zum Beispiel am Handy des Hosts, an der Bluetooth-Box des Hosts oder am Handy bzw. der Box eines Gasts. Jeder im Jam kann sie wählen (großer Player → Warteschlange → Ausgabe-Knopf rechts oben, oder auf der Jam-Seite). Beim Wechsel zieht die Wiedergabe samt Warteschlange und Stelle auf das neue Gerät um.
- **Mitbestimmen:** Jeder kann mit der ganz normalen Bedienung der App starten, pausieren, spulen, weiterspringen und Lieder oder Playlists einreihen, auch Lieder, die das abspielende Handy selbst nicht hat (Streaming im WLAN).
- **Im Jam ist Bearbeiten gesperrt**, für alle Mitglieder: keine Änderungen an Dateien, Tags, Covern, Sperren oder Löschen, damit sich nichts ändert, während andere zuhören. Nur wenn alle in den Developer Options „Allow editing in Jam“ einschalten, ist es erlaubt.
- **Vollsperre gilt auch im Jam:** Gesperrtes teilt kein Handy. Was du selbst voll gesperrt hast, siehst du auch bei anderen nicht.
- **Profil:** Unter Optionen → Profil stellst du Namen und Profilbild ein, die andere im Jam sehen.
- Wurde jemand entfernt und will wieder rein, bekommt der Host eine Anfrage.
- **Musik übernehmen:** Die Bibliothek der anderen ansehen und Lieder, Alben, Interpreten oder ganze Playlists aufs eigene Handy holen. Interpret, Album, Cover und Playlist-Zuordnung kommen mit, die Dateien landen in `Music/<Interpret>`. Lieder, die du schon hast (gleiche Regeln wie die Duplikat-Suche), werden nicht doppelt geladen. Neues erscheint in „Neue Lieder“.
- **Sichtbarkeit:** Mit „Im WLAN sichtbar“ schaltest du das Finden und die Pop-ups ab.
- Für das Streaming im lokalen Netz erlaubt die App unverschlüsselte Verbindungen (`http`). Das betrifft nur Verbindungen zwischen den Handys im WLAN, der Zugang ist durch einen Jam-Schlüssel geschützt.

- **Privates verbergen:** Jam-Seite → „Nicht im Jam teilen“ (Ordner anhaken), oder im Drei-Punkte-Menü von Lied, Interpret oder Album. Andere sehen es dann gar nicht.
- **Übernehmen nur mit Nachfrage:** vor dem Jam einschalten (Jam-Seite oder Pop-up). Dann fragt die App dich, bevor jemand deine Lieder übernimmt. Im Jam lässt sich das nicht mehr ändern.
## Design

- Optionen → Design: Hell, Dunkel oder wie das System. Dazu Farbvorlagen mit Vorschau, zum Beispiel „Musikplayer“ (Standard), Ozean, Wald, Beere, Lavendel, Sonnenuntergang, Graphit, Mitternacht und die Systemfarben.

## Sicherung (Neuinstallation)

- Die App sichert automatisch alles, was sie selbst speichert, in den Ordner `Musikplayer-Sicherung` im Handyspeicher: Playlists, Hörbücher, Lieblingssongs, Zähler, Zuordnungen, Cover, Sperrliste, Einstellungen und Profil. Der Papierkorb liegt ebenfalls dort.
- Nach dem Neuinstallieren fragt die App beim ersten Start, ob alles wiederhergestellt werden soll.
- Optionen → Sicherung (ganz unten): „Jetzt sichern“, Sicherungen wiederherstellen oder löschen, automatische Sicherung an/aus.
- Wichtig: Die Musikdateien müssen an denselben Stellen liegen, denn die Zuordnungen hängen an den Pfaden.

## App-Update

- Die App sucht beim Start in den GitHub-Releases nach einer neuen Version. Gibt es eine, erscheint „Update bereit“ → „Installieren“, danach kommt die Bestätigung von Android.
- Versionen heißen 1.1, 1.2, 1.3 … (jeder Build auf GitHub zählt eins hoch). In Optionen → App-Update siehst du die installierte Version, kannst die automatische Suche abschalten oder „Jetzt suchen“ tippen.
- Das funktioniert nur, wenn das Repository öffentlich ist.

## Bibliothek, Suche und Aufbau

- **Danach ähnliche Musik:** Am Ende einer Liste geht es mit passenden Liedern weiter (✦ in der Warteschlange, abschaltbar in Optionen).
- **Sprache:** Mikrofon im Suchfeld („Spiel …“ spielt direkt), „Spiele … mit Rolofy“ über Google, Suche in Android Auto.
- **Was ist neu:** Optionen › App-Update zeigt den Versionsverlauf (Quelle: `app/src/main/assets/CHANGELOG.md`, oberster Abschnitt = Release-Text). Bei jedem Update dort einen Abschnitt oben ergänzen.

- Die Bibliothek hat vier Reiter: **Bibliothek** (alle Titel), **Interpreten**, **Alben** und **Genres**.
- **Genres** kommen aus der Datei oder werden anhand des Interpreten erkannt (✦ = automatisch, vorläufig). Ändern über Bearbeiten › Genres (einzeln, Interpret/Album oder Mehrfachauswahl), eigene Genres möglich. Das Genre steht klein im großen Player (Handy und PC).
- Das Suchfeld oben in der Bibliothek sucht überall: Titel, Interpreten, Alben, Genres, Playlists und Hörbücher, mit Vorschlägen. Einen eigenen Such-Reiter gibt es dafür nicht mehr.
- Die gewählte Sortierung bleibt auch nach einem Neustart erhalten.
- Alle Reiter sind gleich aufgebaut:
  1. Suchfeld.
  2. Oranger Knopf (Umschalter bzw. „+ Neue Playlist“).
  3. Buchstabenleiste.
  4. Eine feste Leiste mit Anzahl, Filter (♥ bzw. ★), Ansicht (Kachel/Liste) und Sortierung (Standard: Meistgehört).
- Bei Playlists und Hörbüchern sucht das Feld nur in diesem Reiter.

## Bibliothek und Ordnung

- **Reiter unten:** Bibliothek (mit Interpreten und Alben), Playlists, Hörbücher, Jam, Optionen.
- **Interpreten:** eigene Seite mit Profilbild, „Alle Songs abspielen“, Shuffle, Meistgehört und Alben. Mit einem Stern markierst du Favoriten-Interpreten und kannst die Liste darauf filtern.
- **Playlists und Hörbücher/Podcasts:** getrennte Listen, ineinander umwandelbar. Alles liegt nur in der App, es werden keine Dateien kopiert. Lieblingssongs sind eine eigene Liste mit Herz.
- **Suche:** sucht live in Titeln, Interpreten und Playlists, ohne Rücksicht auf Akzente und Groß- oder Kleinschreibung.
- **Sperrliste mit zwei Stufen:** Orange sperrt nur aus Bibliothek und Shuffle, Rot (Vollsperre) auch aus der Suche. Gesperrt werden können Lieder, Interpreten und Ordner.
- **Zuletzt hinzugefügt:** neue Lieder werden erkannt und separat gezeigt, damit du sie einsortieren kannst.

## Bedienung

Überall dieselbe Logik, in jeder Liedliste:

- Nach rechts wischen = Lieblingssong, nach links wischen = Warteschlange.
- Lange drücken = Mehrfachauswahl.
- Schnellsymbole in der Zeile: Wiedergaben, Herz, Zu Playlist, Sperren, dazu ein Menü.
- Tippen auf den Interpreten öffnet ihn, die Zurück-Taste führt dorthin zurück, wo du warst.
- Tippen auf eine Meldung wie „Zu Lieblingssongs hinzugefügt“ öffnet das Ziel.
- Löschen und Entfernen sind farblich getrennt (Rot für Löschen, Orange für Änderungen an Dateien). In Playlists und Hörbüchern heißt die Aktion „Aus Playlist entfernen“.
- Listengröße Small, Medium und Large mit echter Dichte.

## Was die App intern macht

### Namen bereinigen (nur Anzeige und Sortierung)

- Führende Tracknummern werden entfernt (`01 - Song`, `1. Song`, `01_Song`, `(01) Song`).
- Namen wie `2Pac`, `50 Cent`, `10cc`, `3 Doors Down` und `1979` bleiben unangetastet. Bei Dateien ohne Trennzeichen wie `1 Song` greift die Regel nur, wenn die Mehrheit der Dateien im Ordner so aufgebaut ist.
- Unterstriche werden zu Leerzeichen, Dateiendungen im Namen (`Song.mp3.mp3`) verschwinden.
- Steht der Interpret schon im Titel (`Ice Cube - Titel`), wird er herausgenommen. Das funktioniert auch bei Schreibvarianten wie `AC/DC`, `AC-DC` und `ACDC`.
- Doppelte Titelteile (`Titel - Titel`) werden zusammengefasst, eigene Wörter wie „(Official Video)“ kannst du in den Einstellungen als Filter pflegen.

### Dateien umbenennen und sortieren (nur auf deinen Wunsch)

- **Datei bearbeiten:** Name und Interpret ändern, Dateinamen aus den bereinigten Namen übernehmen. Der orange Speichern-Knopf im Player macht das mit einem Tipp.
- **Interpret zuordnen:** für einzelne Lieder oder viele auf einmal. Optional werden die Dateien in `<Speicher>/Music/<Interpret>` verschoben. Eine SD-Karte bleibt dabei eine SD-Karte.
- **Schutz vor Chaos:** Lieder, die schon in einem Interpreten- oder Album-Ordner liegen, werden nie herausgezogen. Du kannst einstellen, ob Schnell-Speichern verschieben soll.
- **Pfade nachziehen:** Nach jedem Verschieben oder Umbenennen werden Playlists, Favoriten, Sperren, Wiedergabezähler und Zuordnungen auf den neuen Pfad umgestellt. Nichts geht verloren.
- **Datei zeigen:** öffnet den Ordner im Dateimanager.
- Verändert wird nichts ohne Bestätigung. Löschen gibt es immer mit Rückfrage.
- **Papierkorb:** Gelöschte Lieder kommen zuerst in den Papierkorb (Optionen → Papierkorb) und werden nach 30 Tagen endgültig gelöscht. Dort kannst du sie anhören (antippen), wiederherstellen (einzeln, mehrere per langem Drücken oder alle) oder endgültig löschen bzw. den Papierkorb leeren. Wiederhergestellt wird an den alten Ort, mit Playlists, Favoriten und Zuordnungen. Direkt nach dem Löschen geht auch „Rückgängig“ in der Meldung.

### Interpreten erkennen und zuordnen

- Interpret kommt aus dem Tag, sonst aus dem Ordnernamen. Ordner ohne Interpret prüfst du in den Einstellungen.
- Ähnliche Schreibweisen (Tippfehler, `X feat. Y`, andere Schreibung) werden vorgeschlagen, damit ein Interpret nicht doppelt auftaucht.

### Lautstärke angleichen (Normalisieren)

- Im Aktionsmenü jedes Liedes, im großen Player und in der Mehrfachauswahl: **„Lautstärke angleichen …“**. Das Symbol ist orange, weil die Datei geändert wird.
- Gemessen wird die Lautheit über das ganze Lied nach EBU R128 (LUFS), so wie bei Spotify, YouTube und Apple Music. Angepasst wird gleichmäßig auf **−14 LUFS**, mit Schutz vor Übersteuern.
- **MP3:** verlustfrei in der Datei, wie mp3gain. Nur der Lautstärkewert jedes Frames wird geändert, in Schritten von 1,5 dB. Nichts wird neu kodiert, Tags bleiben, und andere Player spielen das Lied danach ebenfalls angeglichen.
- **WAV:** Die Samples in der Datei werden umgerechnet.
- **FLAC, M4A, OGG, OPUS:** Diese Formate lassen sich auf dem Handy nicht ohne Qualitätsverlust ändern. Die App gleicht sie beim Abspielen an, die Datei bleibt unverändert.
- Über denselben Menüpunkt lässt sich jederzeit die **Original-Lautstärke wiederherstellen**.

### Lückenlos abspielen (früher „Stille überspringen“)

- Die App liest jedes Lied einmal durch und sucht den ersten und den letzten Ton, der lauter als eine einstellbare Schwelle ist.
- Gespielt wird nur von „erster Ton minus Vorlauf“ bis „letzter Ton plus Nachlauf“. Der Hall bleibt dabei stehen. Pausen mitten im Lied bleiben unberührt.
- Die Datei selbst wird nie verändert. Das Ergebnis wird pro Lied gespeichert und gilt nur für die aktuelle Schwelle.
- Beim ersten Abspielen wird zuerst nur der Anfang untersucht, damit das Lied sofort startet. Die vollständige Analyse läuft im Hintergrund nach.
- Streng eingestellt: Als still gilt erst, was leiser als −60 dB ist (Stufen „Nur echte Stille“ −70 dB, „Normal“ −60 dB, „Mehr kürzen“ −48 dB). Jede stumme Stelle am Anfang und Ende wird gekürzt, egal wie kurz; davor bleiben 0,3 Sekunden Vorlauf. Leise Intros (z. B. Filmmusik) gelten nicht als still und bleiben.
- Einzelne Lieder nie kürzen: im Drei-Punkte-Menü „Anfang/Ende nicht kürzen“.
- Stufe, Vorlauf und Hall stellst du in den Optionen über ⚙ neben „Lückenlos abspielen“ ein.

### Duplikate

- Verglichen werden ähnlicher Name, ähnliche Dateigröße und gleiche Länge, nur über Metadaten.
- Die Seite hilft mit „Rest markieren“ und Löschen mit Bestätigung, außerdem mit Dateinamen übernehmen und Aufräumen.

### Cover

- Lieder, Interpreten, Playlists und Alben haben Cover. Fehlt eines, wird automatisch ein Bild aus den enthaltenen Liedern zusammengesetzt. Eigene Bilder gehen vor.
- **Cover-Suche:** sucht live über iTunes, Deezer und MusicBrainz (Alben, Lieder und Interpreten-Fotos), seitenweise mit „Seite x von y“. Ein Tipp auf einen Vorschlag sucht nur nach Interpret, Album oder Titel. „Im Browser suchen“ öffnet die Bildersuche; ein gespeichertes Bild wählt man dann über „Aus meinen Bildern“.
- **Zu Playlist hinzufügen:** Playlists, die das Lied schon enthalten, stehen oben und sind mit „schon drin“ markiert.
- **Markieren:** Solange Lieder markiert sind, öffnet ein Tipp auf den Interpreten nicht dessen Seite. Bricht man einen Dialog ab (Playlist, Löschen, Interpret, Cover), bleibt die Auswahl erhalten.
- Cover lassen sich einzeln und für mehrere Lieder gleichzeitig ändern.
- Ein interner Cover-Dienst reicht die Bilder auch an Android Auto weiter.

### Speicher

- Alles, was die App selbst speichert (Playlists, Favoriten, Sperren, Zuordnungen, Einstellungen, Schnitt-Ergebnisse), liegt in einer JSON-Datei in den App-Daten. Deine Musikdateien bleiben unberührt, solange du nichts ausdrücklich änderst.
- Playlist-Einträge sind Pfade, keine Kopien. Beim Hinzufügen bereits vorhandener Lieder kommt eine Warnung mit „Doppelte überspringen“.

## APK über GitHub bauen

1. Neues GitHub-Repository anlegen und den Inhalt dieses Ordners hochladen, auch den versteckten Ordner `.github` und die Datei `debug.keystore`.
2. Unter **Actions** startet der Bau automatisch (ca. 3–5 Minuten).
3. Fertige APK: **Releases → „Rolofy (neueste Version)“ → Rolofy.apk**, oder unter Actions → Lauf → Artifacts.
4. APK auf dem Handy öffnen, „Installation aus unbekannten Quellen“ erlauben, installieren.
5. Beim ersten Start „Zugriff auf alle Dateien“ erlauben.

Updates: Code ändern, hochladen, neue APK laden und drüberinstallieren (gleiche Signatur).

## Android Auto

Die App meldet sich als Medien-App. Weil sie nicht aus dem Play Store kommt, muss in der Android-Auto-App auf dem Handy die Entwicklereinstellung **„Unbekannte Quellen“** aktiviert sein: Android Auto → Einstellungen → Version mehrfach antippen → Entwicklereinstellungen → Unbekannte Quellen.

**Autostart:** In der App Optionen › Wiedergabe › „Im Auto automatisch abspielen“ einschalten. Das Auto muss dafür auch per Bluetooth verbunden sein.

## Für Entwickler und KI-Helfer

Die verbindlichen Arbeitsregeln stehen in [`AI_RULES.md`](AI_RULES.md). Erledigte und anstehende Updates stehen in [`ROADMAP.md`](ROADMAP.md). Kurzfassung: Änderungen gelten app-weit für vergleichbare Stellen, Funktionen und Navigation sollen einheitlich sein, und Build-Status wird ehrlich gemeldet.
