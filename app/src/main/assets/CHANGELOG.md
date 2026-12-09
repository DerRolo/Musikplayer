# Was ist neu

<!--
Versionsverlauf der App. Der oberste Abschnitt wird beim Build automatisch zum Text des GitHub-Releases,
die App zeigt alles unter Optionen › App-Update.
Je Zeile ein Zeichen vorne:  + neu   * verbessert   ! behoben   - entfernt
-->

## Update 109 · 09.12.2026
! PC und Smartphone: Startseite hing beim App-Start im Ladebalken, bis man nochmal „Start“ drückte (dann ging es sofort). Der erste Rechenversuch beim Start schlug offenbar fehl und wurde nie wiederholt. Jetzt bis zu 5 Versuche im Abstand von 3 s; klappt es nicht, steht dort „nochmal versuchen“ statt eines endlosen Balkens, und der Fehler steht im Protokoll

## Update 108 · 09.12.2026
! PC: Startseite und Rolo-AI-Mixe luden nie fertig (Balken unten) – gleiche Ursache wie am Smartphone (Update 106): Ergebnis ging beim Reiterwechsel verloren, Genres/Schlagwörter wurden je Mix neu gerechnet. Jetzt fertig gerechnet, gemerkt, Fehler in einem Abschnitt leeren die Seite nicht mehr
! Smartphone und PC: Die Startseite wird in einem eigenen Arbeitsbereich gerechnet – Hintergrundarbeit („Interpret prüfen“, Genres, Schlagwörter) konnte sie sonst minutenlang nicht drankommen lassen. Das Protokoll enthält „Startseite gerechnet in … ms“

## Update 107 · 09.12.2026
* Smartphone: App-Update mit einem Tippen weniger – „Installieren“ lädt und installiert sofort, die zusätzliche Warn-Abfrage („Trotzdem installieren“) in der App entfällt (der Hinweis steht jetzt im Update-Fenster). Was danach noch kommt („Installieren“, „App scannen“), ist Android bzw. Google Play Protect; abschaltbar im Play Store (Info im Update-Menü)

## Update 106 · 09.12.2026
! Smartphone: Startseite und Rolo-AI-Mixe luden nie fertig („Balken unten“). Ursache: Das Rechnen wurde bei jedem Reiterwechsel abgebrochen und das Ergebnis weggeworfen – bei langer Rechenzeit fing es immer wieder von vorn an. Jetzt wird fertig gerechnet und gemerkt
* Smartphone: Vorschläge (Mix des Tages, Mehr wie …) rechneten die Genres/Schlagwörter aller Lieder bei jedem Mix neu – jetzt einmal und gemerkt. Fehler in einem Abschnitt lassen die übrige Startseite nicht mehr leer

## Update 105 · 09.12.2026
! Smartphone: Nach vielen Umbenennungen/Verschiebungen am PC hielt das Smartphone die Dateien für „gelöscht + neu“ – Klang-ID, Interpret-Prüfung, Genres, Höranzahl und Playlist-Einträge gingen verloren und alles wurde neu gerechnet. Jetzt erkennt das Einlesen umbenannte/verschobene Dateien selbst (gleiche Dateigröße und Länge, eindeutig) und nimmt alle Daten mit – unabhängig davon, ob die Verschiebe-Liste vom PC schon angekommen ist
! Playlists verloren Lieder beim Sync: Lieder, deren Datei gerade umbenannt war oder noch nicht angekommen ist, fielen beim Einlesen der Playlist-Datei heraus und die gekürzte Fassung ging zurück an alle Geräte. Jetzt bleiben solche Einträge stehen. Syncthing-Konfliktdateien von Playlists („… .sync-conflict-… .m3u8“) werden zusammengeführt (Lieder, die nur dort stehen, hinten angehängt) statt als eigene Playlist zu erscheinen oder die Playlist zu überschreiben – Smartphone und PC
! „Interpret prüfen“ fing nach dem letzten Update bei allen Liedern von vorn an (neue Kennung) und nach Umbenennungen erneut. Jetzt gelten frühere Prüfungen weiter, ebenso wenn derselbe Interpret schon bestätigt war – Smartphone und PC
! Smartphone: mögliche Ursache für „App reagiert nicht“ während „Interpret prüfen“ entschärft – das Speichern der Prüfergebnisse hielt die Oberfläche auf
! Startseite/„Für dich“ blieben leer, wenn sie vor dem Einlesen der Bibliothek berechnet wurden (und blieben dann bis zum Aktualisieren leer) – jetzt wird erst mit geladener Bibliothek gerechnet und gemerkt. Smartphone und PC
* Smartphone: Syncthing startet erst ~10 s nach dem App-Start, damit Bibliothek, Bilder und Startseite zuerst fertig sind
* Smartphone: Das Sync-Protokoll („Herunterladen“) enthält jetzt auch das App-Protokoll – Hänger mit Ablaufspur, Fehler, Ladezeiten beim Start und die Dauer der Startseite. Speichern läuft im Hintergrund
* Namen & Interpreten (Smartphone und PC): „Titel - Fassung“ wird nicht mehr als „Interpret - Titel“ gelesen („God's promise - Slowed & Reverbed“, „Interstellar - Super Slowed“, „Journey - Radio Mix“, „Lazy Generation - Edited“, „Melancholic Melody 1 Hour“). Sammlungen, Filme, Spiele und Fassungen („Fallout 4 Soundtrack“, „Fallout: New Vegas“, „Guitar Cover“, „Scrubs 5x01“, „… Theme“) sind kein Interpret – dahinter steht er oft („Fallout 4 Soundtrack - Betty Hutton - …“). „Titel by Interpret“ wird erkannt („Good Neighbor by Lynda Carter“). Steht hinten ein bekannter Interpret, gilt „Titel - Interpret“ („Cherry Blossoms - Jia Peng Fang“). „19xx HITS ARCHIVE: Titel - Interpret“ richtig herum
+ Namen & Interpreten (Smartphone und PC): früher übernommene, nach den neuen Regeln falsche Interpreten werden als Vorschlag zum Prüfen gezeigt („Früher übernommen, wohl falsch: „God's promise“ → „Daniel.mp3““) – mit dem ursprünglichen Titel. Übernehmen stellt Interpret und Namen richtig, Einsortieren holt die Datei in den richtigen Ordner

## Update 104 · 09.12.2026
! Smartphone: Update 103 ließ sich nicht bauen (AdjustUi, Components: beim Umstellen auf Seiten mit Scroll-Anzeige war eine Klammer zu viel stehen geblieben) – behoben. Das Prüfskript übersah den Fehler, weil es nur nach großgeschriebenen Meldungen suchte; jetzt prüft es unabhängig von der Schreibweise

## Update 103 · 09.12.2026
* Smartphone: App-Update mit nur noch einer Warnung – „Installieren“, dann „Trotzdem installieren“: die App lädt die neue Version und Android installiert sie direkt (ab Android 12 ohne weiteres Tippen und ohne „Aktualisieren“-Seite). Verlangt das Gerät doch eine Bestätigung, kommt genau ein System-Dialog; lässt es das stille Update gar nicht zu, öffnet sich automatisch der bisherige Installer. Nach dem Update meldet sich die App mit „Musikplayer aktualisiert – tippen zum Öffnen“
+ Synchronisation sanft stoppen (Smartphone und PC): Schaltest du „Automatisch synchronisieren“ aus oder tippst während eines Syncs auf „Stoppen“, werden die gerade übertragenen Dateien noch fertig gemacht (höchstens 90 s), das Angekommene eingelesen, dann ruht der Abgleich. Nichts wird mitten in einer Datei abgeschnitten, der Rest folgt beim nächsten Sync
* Rolo-AI-Mixe und Mixe für heute öffnen jetzt als richtige Seite wie eine Playlist (Smartphone und PC): Kopf mit Mix-Bild, ▶, Zufall-Schalter, Liederliste mit allen Lied-Menüs, „Als Playlist speichern“ – statt der einfachen Liste im Dialog. Auch aus der Suche und aus „Zuletzt gehört“
* „Spielt aus …“ im großen Player für jede Quelle (Smartphone und PC): Playlist, Rolo-AI-Mix, Mix für heute, Songradio, Interpreten-Radio, Interpret, Album, Genre – antippen bzw. anklicken öffnet sie. Am PC führt auch „Ähnlich wie …“ dorthin
* „Läuft gerade“ überall gleich (Smartphone und PC): Kacheln von Mixen, Mixen für heute, Schnell-Kacheln oben auf Start, Interpreten, Alben, Genres, „Zuletzt gehört“, Interpreten-Radio und neue Lieder zeigen den Equalizer und orange Schrift, solange sie laufen – auch nach dem Wegwechseln und Zurückkommen; Klick darauf pausiert bzw. spielt weiter. Am Smartphone auch in den Interpreten- und Album-Listen der Bibliothek
* Startseite und Wochenmixe bleiben stehen (Smartphone und PC): kein Neuladen mehr beim Reiterwechsel, beim Sync oder nach jedem Lied. Neu gerechnet wird beim App-Start, am Smartphone beim Runterziehen zum Aktualisieren, am PC mit nochmal „Start“ (Haus oder Seitenleiste), wenn die Startseite schon offen ist
! PC: Scrollbalken fehlten auf der Startseite, in den Kachelreihen (Mixe, Zuletzt gehört, Startseite – jetzt mit waagerechtem Balken, da man am PC nicht wischen kann), in den Aufräumen-Listen, Dialogen (Suchwörter, Lied bearbeiten, Interpret prüfen, Eingang), der Vorschlagsliste der Suche und den Treffer-Chips – überall nachgerüstet
! Smartphone: Scroll-Anzeige fehlte auf Start, in „Lieder hinzufügen“, Kombi-Ordner, Mix-Liste, Glocke, Jam-Seite und mehreren Dialogen – nachgerüstet
* Smartphone und PC: Mixe haben überall dasselbe Bild (Farbe plus vier Cover)

## Update 102 · 09.12.2026
+ Smartphone: neuer Reiter „Start“ (wie bei Spotify), ganz links und beim Öffnen der App zuerst. Oben deine zuletzt gehörten Listen als 2er-Kacheln (bis 8: Playlists, Hörbücher, Alben, Interpreten, Genres, Songradios – antippen öffnet sie, das gerade Laufende ist orange). Darunter zum Runterscrollen: „Für dich“ (Rolo-AI-Wochenmixe), „Für heute empfohlen“ (Mix des Tages aus dem zuletzt Gehörten, Mehr wie deine Lieblingssongs, Wiederentdecken, Noch nie gehört – wechseln täglich, öffnen mit Abspielen, Zufall, Als Playlist speichern und Liederliste), „Mehr wie <Interpret>“ (Radio plus ähnliche Interpreten), „Deine Lieblings-Interpreten“, „Neu in deiner Bibliothek“ und „Wieder reinhören“ (oft gehörte Alben, die über 45 Tage nicht liefen). Gerechnet wird im Hintergrund; nochmal auf „Start“ tippen springt nach oben
* Smartphone: Reiter-Reihenfolge jetzt Start · Bibliothek · Playlists · Hörbücher · Optionen
* Smartphone: Jam ist kein eigener Reiter mehr – zu finden unter Optionen › Jam sowie als „Jam starten“ (bzw. „Jam öffnen“, wenn einer läuft) im Menü jeder Playlist/jedes Hörbuchs und im Lied-Menü. Die Jam-Leiste unten und Jam-Einladungen öffnen die Jam-Seite wie bisher; Zurück oder ein Reiter schließt sie
+ PC: Startseite wie bei Spotify (ohne Werbung) – die App öffnet jetzt dort statt im großen Player. Erreichbar über das Haus links neben der Suche und „Start“ oben in der linken Leiste. Oben deine zuletzt gehörten Listen als Kacheln (2 Reihen à 4; Playlists, Hörbücher, Songradios – auch was du am Smartphone zuletzt gehört hast; beim Drüberfahren ▶), darunter „Für dich“ (Rolo-AI-Wochenmixe), „Für heute empfohlen“ (Mix des Tages, Mehr wie deine Lieblingssongs, Wiederentdecken, Noch nie gehört – wechseln täglich), „Mehr wie <Interpret>“ mit Interpreten-Radio, Lieblings-Interpreten, Neu in deiner Bibliothek und Wieder reinhören – gleiche Regeln wie am Smartphone
+ PC: Der Mini-Player ist beim Start nicht mehr leer – zuletzt Gehörtes (Warteschlange, Lied, Stelle, Zufall, Wiederholen) wird gemerkt und nach dem Einlesen des Musikordners pausiert geladen; ▶ spielt an der Stelle weiter
+ PC: Alben, Interpreten und Genres kommen jetzt auch in den Verlauf (gleiche Kennungen wie am Smartphone) und erscheinen oben auf der Startseite als Kacheln – Klick öffnet Album, Interpretenordner bzw. Genre. Auf der Playlist-Seite unter „Zuletzt gehört“ bleiben wie bisher nur Playlists und Songradios. Im großen Player steht bei „Ähnlich wie …“ jetzt der Album-/Interpreten-/Genre-Name

## Update 101 · 08.12.2026
! PC ließ sich nicht bauen: MoodWords.kt fehlte im Repo (kam mit Update 25, ist aber nie angekommen – wie damals am Smartphone). Alle Dateien von damals (MoodWords, Schlagwörter, Textsuche, Sync-Ansicht) erneut mitgeliefert
* Zufall ist jetzt überall ein Schalter (wie bei Spotify), Smartphone und PC: das Zufall-Symbol in Playlist-, Album-, Interpreten-, Genre- und Verlaufs-Köpfen sowie in der Liederliste schaltet nur an/aus (orange = an) und spielt NICHT mehr sofort los. ▶ startet die Liste – bei Zufall an mit zufälligem ersten Lied, der Rest gemischt. Auch ▶ auf Kacheln (Alben, Interpreten, Genres, Playlists) folgt dem Schalter (vorher spielten Interpreten- und Genre-Kacheln immer zufällig). Der Zustand gilt je Playlist, sonst einer für die Bibliothek; läuft die Liste gerade, schaltet er die Wiedergabe mit um. Startet der PC eine Liste auf dem Smartphone, nimmt das Smartphone den Zufall-Zustand mit
+ „Lieder hinzufügen …“ im Menü jeder Playlist bzw. jedes Hörbuchs (Smartphone und PC; am PC zusätzlich „+ Hinzufügen“ im Playlist-Kopf): in der Bibliothek suchen und mit + direkt hinzufügen, ✓ = schon drin; ohne Suchwort die zuletzt neuen Lieder; bei Hörbüchern auch Hörbuch-Dateien
+ PC: Rechtsklick öffnet das Aktionsmenü auch auf Playlists/Hörbüchern (Kachel und Liste) und auf Interpreten, Alben und Genres (Abspielen, Als Nächstes, Warteschlange, Zu Playlist …) – vorher nur bei Liedern
+ Dein Geschmack, auf Smartphone und PC gleich und geteilt („.musikplayer/<Gerät>.taste“, je Eintrag gilt die jüngste Entscheidung):
  - „Aus Geschmacksprofil ausschließen“ (Lied-Menü › Dieses Lied; am PC im Lied-Menü): kommt in Songradio, Vorschlägen und Rolo-AI-Mixen nicht mehr vor – abspielen, suchen, Playlists bleiben. Zurücknehmen: „Wieder ins Geschmacksprofil“
  - „Passt hier nicht rein“ (Lied-Menü, nur während ein Songradio oder Rolo-Mix läuft): kommt in DIESEM Songradio / Mix nicht mehr; läuft es gerade, geht es gleich weiter
  - „Wie fühlt sich das an? …“: deine Einschätzung, mehrere Stimmungen ankreuzbar (traurig, ruhig, kraftvoll, tanzbar, schnell, langsam, dunkel, fröhlich), dazu zum Vergleich, was die Klang-Analyse meint. Nur ein Richtwert: die Suche findet das Lied auch über diese Wörter, Songradio und Vorschläge bevorzugen Lieder mit gleicher Stimmung und meiden Gegensätze (ruhig ↔ kraftvoll, langsam ↔ schnell, traurig ↔ fröhlich)
* Suche neu, wie bei Spotify – Smartphone und PC mit demselben Such-Code (gleiche Treffer, gleiche Reihenfolge): Beim Tippen erscheinen oben Vorschläge – Suchbegriffe zum Vervollständigen („interste“ → „interstellar“, „interstellar piano“; die Eingabe fett) und gemischte Top-Treffer aus Titeln, Interpreten, Alben, Playlists, Hörbüchern, Genres und Rolo-AI-Mixen, höchstens 3 je Art, nach Passgenauigkeit (ganzer Name gleich > beginnt so > ein Wort beginnt so > enthalten) plus etwas Gewicht für Oftgehörtes. Titel werden jetzt mit vorgeschlagen (vorher kamen erst Interpreten und Alben)
* Smartphone: Darunter die Abschnitte, die Art mit dem besten Treffer zuerst; je 3 Einträge (Titel: 5) mit „Alle … anzeigen“ – keine lange Album-Liste mehr. Mixe auch in den Vorschlägen (antippen öffnet den Mix)
+ PC: Vorschlagsliste unter dem Suchfeld oben (wie Spotify): ↑ ↓ wählen, Enter öffnet bzw. sucht, Esc schließt; Titel spielt, Interpret/Album/Genre/Playlist öffnet, Mix öffnet den Mix. Die Bibliothek darunter filtert wie bisher mit
! Smartphone: Tippen in der Suche war extrem zäh (Sekunden je Buchstabe). Ursachen: die Liste „alle Lieder ohne Gesperrte und Hörbücher“ wurde bei jedem Zugriff neu gefiltert (mehrmals je Tastendruck, 5800 Lieder), und alle Treffer wurden bei jedem Buchstaben in der Bedienung berechnet. Jetzt: Liste zwischengespeichert, Such-Index einmal im Hintergrund, Suche im Hintergrund mit kurzer Tipp-Pause – das Feld bleibt flüssig, die alten Treffer bleiben stehen, bis die neuen da sind
* Alben prüfen › Ein Titel (Smartphone und PC): zeigt nur noch auffällige Fälle – Platzhalter statt Albumname („mp3“, „Unknown“, „YouTube“), Spuren von Download-Seiten oder Kanälen im Albumnamen („yt1s.com“, „VEVO“, „Lyric Video“); der Grund steht dabei. Bei dir sind das aktuell 9 Alben namens „mp3“. Normale Alben, von denen du nur ein Lied hast (bei dir über 2300), nur noch über „Alle … zeigen“
! Smartphone, Prüfdaten exportieren: wartete endlos auf die Duplikatsuche (zu schwer fürs Smartphone). Duplikate kommen jetzt nur mit, wenn sie schon gesucht sind; sonst steht „nicht berechnet“ in der Datei
* Interpret-Erkennung nach Auswertung deiner Prüfdaten (5802 Lieder, Smartphone und PC gleich): weniger „bitte prüfen“ ohne Grund (in den Daten nachgerechnet: 284 → rund 85). Erkannt werden jetzt Uploader-Namen als Tag („The78Prof“, „dino4ever“, „xDisneyQueen“ – ein Wort mit Ziffern, „_“, „.“ oder Binnen-Großbuchstaben) und mehr Kanal-Wörter (World, Gaming, Series, Productions, Vintage, Vinyl, Oldies, Soundtrack …). „Titel - Interpret“ wird erkannt, wenn hinten ein Interpret deiner Bibliothek steht oder ein Klammer-Zusatz wie „(… OST)“ bzw. vorn ein Jahr „(1944)“ steht – der neue Name ist dann der Titel („Mr. Sandman - The Chordettes“ → „Mr. Sandman“). Jahr vorn wird abgezogen („1949 Doris Day - …“). Kein Widerspruch mehr bei: Tag-Interpret hinten im Namen („Never Thought - Ja Rule & Ashanti“), Fassungs-Vermerken hinten (Slowed & Reverb, Trap Beat, Part 1, Orchestral, From '…' Soundtrack, Jahreszahl), Tag-Interpret mit 5+ Liedern bei dir und vorn niemand Bekanntes (Bee Gees, Eric Clapton …). Vorher übersehen: „Christina Aguilera - … (Live …)“ mit Tag „Rap World“ (das „Live“ in Klammern zählte als Fassung)
! Namensvorschlag ließ den Interpreten stehen, wenn er mit Satzzeichen endet („Wham! - Last Christmas“ → jetzt „Last Christmas“)
! PC, Namen & Interpreten: bei erkanntem Interpreten fehlte teils der neue Name („Dean Martin - Welcome to My World“ mit Kanal-Tag) – der Name wird jetzt aus dem erkannten Titel gebildet
* Interpret prüfen (MusicBrainz), Smartphone und PC: zählt jetzt alle Mitwirkenden einer Aufnahme und den eigentlichen Interpreten hinter „genannt als“ – „2Pac → Makaveli“, „2Pac; Snoop Dogg → Snoop Dogg“, „Ice Cube → Mack 10“ gelten jetzt als bestätigt statt als Änderungsvorschlag. Liegt ein Lied im Ordner seines Interpreten („HipHop/2Pac/…“), zählt ein Gegenvorschlag deutlich weniger. Am PC erscheinen Vorschläge erst ab 80 % (wie am Smartphone) – darunter waren es fast immer andere Lieder mit gleichem Titel („2Pac → KISS“, „2Pac → OneRepublic“). Alle Lieder werden dafür einmal neu geprüft (läuft im Hintergrund, ca. 1 Lied pro Sekunde); alte Ergebnisse zählen bis dahin nicht mehr
! Duplikate: „Szene 1“ und „Szene 5“ galten als gleich (die Nummer am Ende wurde wie bei „Lied (2)“ weggelassen) – verschiedene Nummern am Ende sind jetzt verschiedene Stücke. Ohne Klang-ID gelten ganz verschiedene Interpreten (Cover: Louis Armstrong / Van Morrison) nicht mehr als Duplikat
* Syncthing-Konfliktkopien („….sync-conflict-…“) tauchen nicht mehr unter Namen & Interpreten auf (die gehören unter Duplikate)
+ Prüfdaten exportieren (PC: Optionen › Aufräumen links und Optionen › Update; Smartphone: Optionen › Aufräumen, ganz unten): eine Datei (JSON) in „Downloads“ mit allem, was Aufräumen und Erkennung herausfinden – Namensvorschläge und erkannte Interpreten mit Sicherheit, Grund und „sicher ja/nein“, Interpret prüfen (MusicBrainz, auch Abgelehnte), ohne Interpret, Einsortieren, Kombi-Ordner, ähnliche Alben (mit Titeln und Prozenten), Alben mit einem Titel, Duplikat-Gruppen, Namen-Filter; dazu je Lied Original-Tags, fester Interpret, was die App zeigt, Genres, Wörter der erweiterten Textsuche, Hörbuch ja/nein. Zum Weitergeben, um die Erkennung zu prüfen und zu verbessern. Enthält Pfade und Namen der Musik, keine Audiodaten
* Rolo AI drängt sich nicht mehr vor: Die Wochen-Mixe stehen im Playlists-Reiter als erste Zeile IN der Liste und scrollen beim Runterscrollen mit weg (vorher fest oben, halber Bildschirm). Beim Suchen stehen passende Mixe ganz unten unter deinen eigenen Treffern (Smartphone zusätzlich ganz unten in der großen Suche). In der Bibliothekssuche gibt es keine mehr (PC: blieben beim Wechsel zwischen Interpreten, Alben und Genres stehen). Smartphone und PC gleich
+ Rolo-AI-Mixe haben ein Bild: Cover von bis zu vier verschiedenen Alben aus dem Mix, darüber die Mix-Farbe für den Namen
+ Smartphone: Hänger-Protokoll – meldet Android „App reagiert nicht“, steht beim nächsten Start im Protokoll, wo die App hing (ab Android 11). Zusätzlich hält ein Wächter fest, wenn die Bedienung länger als 3 s blockiert ist, mit der Stelle und der Dauer. Damit lässt sich die Ursache der Hänger beim Hintergrund-Sync finden (Optionen › Update › Protokoll)
! Interpret-Erkennung (Smartphone und PC): Stand im Tag ein Uploader/Kanal wie „7clouds Christmas Music“ und im Namen „Frank Sinatra - Santa Claus …“, galt der Kanal als Interpret und der Vorschlag ließ „Frank Sinatra - “ stehen – trotzdem mit 97 %. Jetzt wird der Widerspruch erkannt: Ist der Interpret aus dem Namen schon in deiner Bibliothek und sieht der Tag nach Kanal/Sammlung aus (Music, Lyrics, Records, Channel, TV, Hits …) oder steht er im Namen nur als Gast („feat. 6ix9ine“), gilt der Name (sicher, mit Grund). Sonst erscheint der Interpret aus dem Namen als Vorschlag unter „Prüfen“ (60–85 %) und nicht mehr bei „Alle sicheren übernehmen“. Der neue Dateiname wird dann gleich ohne den Interpreten vorn gebildet. Kein Widerspruch: „Titel - Remastered/Live …“, „Album - 01 - Titel“, Tag-Interpret vorn oder hinten im Namen
+ Namen-Filter jetzt auch am PC (Optionen › Aufräumen › Namen-Filter: hinzufügen, entfernen, Vorlagen mit Trefferzahl) und eine gemeinsame Liste mit dem Smartphone: die zuletzt geänderte gilt auf beiden Geräten, auch Löschungen. Bisher las der PC die Liste des Smartphones nur mit
+ „Neu prüfen“ (Smartphone: ↻ in Aufräumen und in Namen & Interpreten; PC: links oben in Aufräumen und in Namen & Interpreten): holt die gemeinsamen Daten (z. B. neue Filter-Wörter vom anderen Gerät), liest die Bibliothek neu ein und rechnet alle Prüfungen neu
* Kombi-Ordner auflösen, Einsortieren, Namen übernehmen und Rückgängig: großer Fortschrittsbalken in der Mitte, Bedienung gesperrt, bis alles verschoben UND neu eingelesen ist (Smartphone und PC). Vorher fror der PC kurz ein und die Ordner standen danach noch bis zu ~30 s in der Liste – das lud zum doppelten Klicken ein
! PC: wurde der Musikordner gerade eingelesen, ging eine weitere Anfrage zum Neueinlesen verloren (z. B. nach dem Verschieben) – die Liste blieb veraltet. Jetzt wird danach noch einmal eingelesen
+ PC: Optionen › Aufräumen ist jetzt der Sammelplatz für alle Ordnungs-Werkzeuge (wie am Smartphone): links die Bereiche mit der Zahl, wie viel dort zu prüfen ist (✓ = nichts zu tun), rechts der Bereich als Tabelle – Namen & Interpreten, Interpret prüfen, Ohne Interpret, Einsortieren, Kombi-Ordner, Alben prüfen, Duplikate
+ PC: Namen & Interpreten – jetzt Dateiname, neuer Name, Interpret (bisher → erkannt, mit Grund) und Sicherheit in %. Filter Sicher / Prüfen / Alle, Suche, Sortieren über die Spaltenköpfe, ▶ reinhören, ✎ volle Bearbeitung, ✓ einzeln übernehmen, Häkchen für „Auswahl übernehmen“ und „Alle sicheren übernehmen“. Umbenannt wird in einem Rutsch (einmal neu einlesen statt nach jeder Datei); das gerade laufende Lied wird übersprungen und gemeldet
+ PC: Ohne Interpret – Ordner mit Liedern ohne Interpret, aufklappbar, reinhören, einen Interpreten (mit Vorschlägen aus deinen Interpreten) für den ganzen Ordner oder die angehakten Lieder setzen – mit dem Smartphone geteilt
+ PC: Einsortieren – Lieder mit zugeordnetem Interpret, die nicht in dessen Ordner liegen, in „Musikordner\<Interpret>“ verschieben (abwählbar, mit Bestätigung); gleiche Regel wie am Smartphone
* PC: Alben prüfen zeigt jetzt Cover; ähnliche Alben stehen als Karten nebeneinander (Cover, Name, Interpret, Zahl und Länge der Lieder), Klick wählt den Namen, der bleibt; „Titel zeigen“ klappt die Lieder jedes Albums mit ▶ zum Reinhören auf. „Ein Titel“ mit Cover, Lied, Länge, Playlists, in denen es steht, und ✎ Bearbeiten
* PC: Verschiebungen für das Smartphone (welche Datei wohin) werden jetzt bis zu 5000 gemerkt statt 500 – damit bei „alle übernehmen“ nichts verloren geht, bevor das Smartphone es liest

## Update 100 · 08.12.2026
! Smartphone und PC ließen sich nicht bauen: Hörbuch-Ordner (BookFolders) verglich wegen fehlender Klammern eine Zahl mit einem Paar – behoben
! Smartphone ließ sich nicht bauen: MoodWords.kt (Stimmungswörter, kam mit Update 25) fehlte im Projekt – erneut mitgeliefert
+ „Rolo AI“-Playlists (Smartphone und PC): im Reiter Playlists „Für dich · von Rolo AI“ – Mixe, die jede Woche neu gemischt werden: deine häufigsten Genres, nach Klang (ruhig, kraftvoll, Groove, hell/dunkel), Neuzugänge der letzten 60 Tage und „Rund um …“ deine meistgehörten Interpreten. Beim Suchen (Playlists-Reiter und „Alles suchen“) entstehen passende Playlists zum Suchwort, auch mit verwandten Wörtern (z. B. Christmas ↔ Weihnachten). Reihenfolge mit Fluss (klanglich ähnliche Lieder nacheinander), höchstens 3 Lieder je Interpret, wechselnde Namen. Auf jeder Kachel ▶ und „+“ (als normale Playlist zur Bibliothek hinzufügen – bleibt dauerhaft); geöffnet: Abspielen, Zufall, „+ Bibliothek“. Ersteller: Profilname + „AI“. Handy und PC nutzen denselben Generator – bei gleicher Bibliothek dieselben Listen. Keine echte KI: Regeln aus deinen Daten (Genres, Schlagwörter, Klangprofil, Hörverlauf)
+ Hörbuch-Ordner: ein Ordner als Hörbuch gilt für alles darin – auch für später hinzugefügte Dateien; wird eine Datei aus dem Ordner verschoben, ist sie wieder Musik. Smartphone: Aufräumen › Interpreten & Ordner › Ordner › „Ordner als Hörbuch“; PC: Menü eines Liedes › „Ordner … als Hörbuch“. Mit dem anderen Gerät geteilt (auch das Aufheben)

## Update 99 · 08.12.2026
+ Hörbücher sind jetzt eine eigene Art (Smartphone und PC): was in einem Hörbuch steckt, gilt automatisch als Hörbuch; dazu im Menü eines Liedes bzw. in der Auswahl „Als Hörbuch markieren“ (und „Kein Hörbuch“). Hörbücher erscheinen nicht mehr in Bibliothek, Suche, Songradio und Mixen – nur bei den Hörbüchern (mit gemerkter Stelle). Sperren bleibt davon getrennt. Die Markierung wird zwischen den Geräten geteilt. Im Reiter Hörbücher: einmaliges Angebot, bisher gesperrte Hörbuch-Dateien als Hörbuch statt gesperrt zu führen
+ Duplikate löschen (Smartphone und PC): Playlists, Hörbücher, Lieblingssongs und Höranzahl gehen auf die behaltene Fassung über (an derselben Stelle; steht sie schon drin, fällt nur der alte Eintrag weg; bleibt keine Fassung, wird der Eintrag entfernt – nie ein toter Eintrag). Löscht der PC, erledigt das Smartphone die Übernahme beim nächsten Abgleich. Rückgängig stellt auch die Zuordnungen wieder her
+ Hörproben am Smartphone (Duplikate, Stille, Aufräumen), während die Ausgabe am PC liegt: laufen jetzt ohne Rückfrage am Smartphone, die Musik am PC wird angehalten. Der PC übernimmt Hörproben nicht mehr und holt die Ausgabe nicht zurück
* Duplikate am Smartphone neu gestaltet: eine Karte je Gruppe mit Stufe und Sicherheit, Cover mit ▶, empfohlene Version orange umrandet, kurze Angaben (Format · Größe · Länge), „Empfohlene behalten“ und „Passt so“
+ Kombi-Ordner aufräumen (Smartphone: Aufräumen › „Kombi-Ordner aufräumen“, PC: Optionen › Aufräumen): Ordner wie „A; B“ – Lieder samt Album-Unterordnern in den Ordner des ersten Interpreten, Playlists und Einstellungen ziehen mit, leere Ordner werden entfernt, Rückgängig möglich. „Nach Interpret einsortieren“ zählt Kombi-Ordner nicht mehr als einsortiert
+ Alben prüfen: „Alle so lassen“ / „Alle behalten“ und die Entscheidungen werden dauerhaft gespeichert und mit dem anderen Gerät geteilt (kommen nicht wieder). Neu auch am PC (Optionen › Aufräumen › Alben prüfen)
* Aufräumen am Smartphone: Zahlen und Listen (Einsortieren, Namen, Alben, Kombi-Ordner) werden zwischengespeichert – beim Zurückgehen sofort da, neu gerechnet nur nach Änderungen an der Bibliothek; „Nach Interpret einsortieren“ rechnete vorher bei jedem Neuzeichnen
+ Namen & Interpreten: „Ändern …“ öffnet die volle Bearbeitung (Name, Interpret, Album, Cover, Genres) mit dem Namensvorschlag schon eingetragen. Am PC: Bearbeiten-Knopf in jeder Zeile von „Interpret prüfen“
* Interpret prüfen am PC: Vorschläge ausklappbar mit eigener Scrollfläche, Filter Sicher / Prüfen / Erledigt (abgelehnte, mit „Wieder prüfen“), Sortieren über die Spaltenköpfe, ▶ reinhören, nur noch eine Fortschrittszahl, kurze Erklärung im ⓘ
* Glocke entschlackt (PC und Smartphone): Statuskarten nur noch mit Überschrift; Ergebnis von „Jetzt synchronisieren“ neutral („Abgeglichen ✓“, „Geprüft“) und nur bei echtem Fehler rot – nicht mehr „nicht abgeschlossen“, wenn der Dateiabgleich nur ruht; „Zuletzt“ mit den letzten 3 Einträgen und „Verlauf“ zum Durchscrollen (bleibt über Neustarts erhalten)

## Update 98 · 08.12.2026
! Update 97 ließ sich am Smartphone nicht bauen (SyncActivity: „private set“ an falscher Stelle eingefügt) – behoben
! Smartphone: lief die App im Hintergrund weiter (z. B. Musik über Nacht), wartete die Bibliothek beim Öffnen auf das komplette Neueinlesen aller Lieder (Ladekreis). Jetzt erscheint sie sofort aus dem Speicher, eingelesen wird im Hintergrund
* Start: das Protokoll zeigt jetzt, wann die Bibliothek sichtbar war und wie lange das Neueinlesen dauerte („Start“) – falls es noch hakt, sieht man, woran

## Update 97 · 08.12.2026
! Geteilte Messwerte kamen oft nie an (Stille & Lautstärke, Interpret prüfen – Smartphone und PC): wurde die Datei des anderen Geräts einmal gelesen, bevor die eigene Bibliothek geladen war, galt sie als erledigt und wurde erst wieder gelesen, wenn sich drüben etwas änderte. Jetzt wird neu gelesen, sobald sich die eigene Bibliothek oder die Empfindlichkeit ändert, spätestens alle 10 Minuten und nach jedem Sync; mit leerer Bibliothek gilt nichts als gelesen. Unterschiedliche Empfindlichkeit auf beiden Geräten steht jetzt im Protokoll (dann wird nicht übernommen)
+ Großer Sync (mehr als 3 Dateien oder 5 MB): Hintergrundaufgaben ruhen auf beiden Geräten, bis er fertig ist (Anzeige „ruht, solange synchronisiert wird“). Danach wird zuerst übernommen, was das andere Gerät schon hat (Messwerte, Interpret-Prüfungen, Klang-IDs, gemeinsame Daten), erst dann geht die Arbeit weiter – so wird nichts doppelt gerechnet. Kleine Abgleiche (die gemeinsamen Dateien) halten nichts an

## Update 96 · 08.12.2026
+ PC: „Interpret prüfen“ (MusicBrainz) gibt es jetzt auch am PC – Optionen › Klang & Suche › Interpret prüfen: Stand, „Fehlende prüfen“, „Alle neu prüfen“ und die Vorschläge als Tabelle (Titel, bisher, gefunden, Sicherheit) mit ✓ übernehmen, ⊘ ablehnen und „Alle sicheren übernehmen“. Läuft automatisch im Hintergrund, mit der gemeinsamen Pause; Zeile bei den Hintergrundaufgaben
+ Interpret prüfen: PC und Smartphone teilen die Ergebnisse über den Sync-Ordner („.musikplayer/<Gerät>.idcheck“) – was eines geprüft hat (auch „nichts gefunden“), übernimmt das andere. Solange der PC prüft, wartet das Smartphone (MusicBrainz: 1 Anfrage je Sekunde pro Internetanschluss)
* Stand der Bibliothek: „Interpret prüfen“ zählt auf beiden Geräten gleich (geprüfte von allen Liedern über 30 s); Genres auf beiden gleich („gesucht oder von Hand gesetzt“ – ein Genre in der Datei allein zählt am Smartphone nicht mehr als geprüft); „Schlagwörter“ heißt jetzt „Schlagwörter (Abfragen je Interpret/Album)“, weil Abfragen gezählt werden, keine Lieder
+ Mehrere Interpreten je Lied (Smartphone und PC): „A; B“ wird immer getrennt (dazu wie bisher „feat.“ und – wenn jeder Teil auch allein vorkommt – „,“, „&“ usw.). Das Lied steht bei jedem Interpreten, Kombinationen wie „A; B“ sind kein eigener Interpret mehr. In Liedzeilen, Player und Seitenleiste ist jeder Name einzeln anklickbar
+ PC: Interpretenliste, Interpretenseite und Suche arbeiten jetzt auch mit Einzelinterpreten (wie am Smartphone)
* Einsortieren in Interpreten-Ordner: bei mehreren Interpreten in den Ordner des ersten – die Datei liegt nur einmal auf der Platte, kein Kombi-Ordner, keine Kopien
! Klang-IDs: werden schon seit Längerem über „.musikplayer/ids“ zwischen PC und Smartphone geteilt (meine Aussage, jedes Gerät rechne selbst, war falsch)

## Update 95 · 08.12.2026
+ Stille & Lautstärke wird jetzt zwischen PC und Smartphone geteilt: jedes Gerät legt seine Messwerte als „.musikplayer/<Gerät>.meas“ in den Sync-Ordner, das andere übernimmt sie für dieselbe Datei (gleicher Pfad und gleiche Größe), statt selbst zu messen. Nur bei gleicher Empfindlichkeit. Eigene Datei wird höchstens alle 3 Minuten neu geschrieben, Fremdes alle 30 s (PC) bzw. ~60 s (Smartphone) geprüft

## Update 94 · 08.12.2026
! PC gibt aus, Smartphone führt: nach Pause ein anderes Lied gewählt → das alte lief noch ~1 s weiter („Nachlauf“). Das Handy meldete „spielt“ schon, bevor es das neue Lied meldete; der PC hob die Pause des alten auf. Jetzt wartet der PC nach einem Liedwechsel auf das neue Lied (höchstens 3 s)
+ Mini-Player (PC und Smartphone): Knopf „Songtext“ – öffnet den großen Player und klappt den Songtext gleich aus (auch wenn der Songtext im Player sonst aus ist)
+ PC Mini-Player: Herz (Lieblingssong) und „Zu Playlist / Hörbuch“ direkt unten
+ PC: Cover von Playlists und Hörbüchern ändern (⋮ › „Cover ändern …“, mit Bildsuche) und eigenes Cover entfernen – wie am Smartphone. Das Smartphone speichert das Cover, daher nur bei Verbindung

## Update 93 · 07.12.2026
* Stille prüfen (Smartphone und PC): Anfang und Ende stehen jetzt zusammen in einem Fenster – beide ansehen, anhören und verschieben
! „Übernehmen“ beim Anfang hat auch das vorgeschlagene Ende fest übernommen (und umgekehrt) – jetzt wird genau das gespeichert, was im Fenster steht
! Stille-Erkennung hat Einblenden, leise Intros und Hall/Ausklingen abgeschnitten (alles unter −60 dB galt als still). Jetzt gehören leise Töne (bis ca. −70 dB), die ohne Pause von mehr als 1 s an die Musik anschließen, zum Lied. Dafür wird neu gemessen: am Smartphone automatisch im Hintergrund, am PC über „Neue messen“ (zählt die alten Messungen mit). Schon übernommene oder von Hand gesetzte Schnitte bleiben, wie sie sind
! PC steuert das Smartphone (und umgekehrt): ein angeklicktes Lied startete versetzt – das nächste oder übernächste. Ursache: fehlten auf dem anderen Gerät Lieder aus der Liste, wurden sie weggelassen, die Nummer des Liedes aber beibehalten. Jetzt wird das angeklickte Lied an seiner Id gefunden; liegt es drüben (noch) nicht, kommt eine Meldung statt eines falschen Liedes
! Smartphone: bei gesperrtem Bildschirm riss die Verbindung zum PC ab und die Hintergrund-Analyse stand, weil Prozessor und WLAN einschliefen. Jetzt bleiben sie wach, solange der PC verbunden ist, Syncthing überträgt oder die Analyse arbeiten darf (gemäß „Im Hintergrund“/„Nur beim Laden“) – 2 Minuten danach wird losgelassen
* Smartphone: Bedienen in den Optionen (Einstellungen, Prüf-Seiten) bremst die Klang-ID-Berechnung nicht mehr – nur noch Bibliothek, Player und Playlists
! PC: das Fenster „Anfang & Ende“ war auf ~560 px begrenzt, Texte brachen Buchstabe für Buchstabe um und „Stopp“ fehlte – jetzt ein eigenes, vergrößerbares Fenster
+ Anfang & Ende (Smartphone und PC): dB-Linien im Verlauf, Grenze für Stille (rot gestrichelt) und für „leise Töne gehören dazu“ (grau gestrichelt), Pegel an der Schnittstelle; am PC zusätzlich Pegel unter der Maus, Klick setzt die Stelle (Handy: Tippen), und „Grenze testen“: die Linien verschieben, erst „Als Empfindlichkeit übernehmen“ ändert die Einstellung (dann wird neu gemessen)
+ Duplikate vergleichen (Smartphone und PC, am PC auch beim Abgleich und im Eingang): alle Fassungen werden zum Anhören gleich laut gemacht (−20 LUFS, ohne Übersteuern), damit man fair vergleicht – nur für die Hörprobe, nichts wird gespeichert oder an der Datei geändert. Angezeigt wird, um wie viel angeglichen wurde („gleich laut: +3,2 dB“). Fehlende Messwerte werden beim Öffnen der Duplikate im Hintergrund vorab gemessen bzw. beim Anhören nachgeregelt
! Stand der Bibliothek (PC): „Stille & Lautstärke“ zählte auch Messungen mit dem alten Verfahren als fertig
! PC: Hörproben (Reinhören beim Abgleich, im Eingang, beim Playlist-Import, bei Duplikaten und in „Stille & Lautstärke“) liefen in eigenen Playern weiter, auch nach dem Verlassen der Seite, und waren nirgends zu sehen. Jetzt endet jede Hörprobe, sobald normale Wiedergabe startet (Lied antippen, Play, Weiter, Zurück, Songradio …), und solange eine läuft, steht über der Player-Leiste „Hörprobe läuft: …“ mit Stopp – auf jeder Seite, auch bei aufgeklapptem Player
! Android Auto: die eigenen Tasten (Herz, Zufall, Wiederholen, Songradio, „Nicht mehr vorschlagen“) kamen im Auto nie an – sie wurden nur an Auto direkt geschickt, Auto liest sie aber aus der System-Mediensitzung. Jetzt gelten sie für die ganze Sitzung; dadurch erscheinen sie auch in der Mediensteuerung/Benachrichtigung am Smartphone
! PC: Update 93 ließ sich nicht bauen (beim Umbau des Fensters waren Teile der Seite „Stille & Lautstärke“ mitgelöscht worden) – wiederhergestellt

## Update 92 · 07.12.2026
+ Suche nach Stimmung über den Klang: „traurig“, „ruhig“, „kraftvoll“, „tanzbar“, „schnell“, „langsam“, „dunkel“, „fröhlich“ (und die englischen Wörter wie „sad“, „calm“, „dance“) finden Lieder auch dann, wenn kein Dienst sie so beschrieben hat – geschätzt aus Tempo, Energie, Helligkeit und Takt (Klangprofile). Deutsch und Englisch gelten auch bei Schlagwörtern gleich (traurig = sad)
+ „Suchwörter ansehen“ (Erweiterte Textsuche, Smartphone und PC): Stimmungen mit Anzahl passender Lieder, die häufigsten Genres und Schlagwörter, und ein Feld zum Ausprobieren – zeigt, worüber ein Wort trifft (Titel/Interpret/Album, Genre, Schlagwort, Klang)
! Suche am Smartphone: Genres wurden nicht durchsucht (am PC schon) – jetzt auf beiden gleich

## Update 91 · 07.12.2026
! Duplikate: Syncthing-Konfliktkopien („….sync-conflict-….mp3“) werden nie mehr zum Behalten empfohlen – empfohlen wird das Original („Original statt Syncthing-Konfliktkopie“). Vorher entschied bei gleicher Qualität die ältere Datei, und das war oft die Kopie (Smartphone und PC)

## Update 90 · 07.12.2026
+ Stille & Lautstärke: Sicherheit je Vorschlag in Prozent und Filter wie bei Namen & Interpreten – Sicher / Prüfen / Alle offenen / Erledigt, „Nach Sicherheit“ sortieren, „Alle sicheren übernehmen“ (Smartphone und PC)
+ Stille & Lautstärke: je Lied ✓ übernehmen („passt so“) und ⊘ ablehnen (dieses Lied nie kürzen bzw. nie angleichen); nochmal tippen = wieder offen. Entschiedenes steht unter „Erledigt“ und taucht nicht wieder als offen auf
+ Stille: Anfang oder Ende antippen/anklicken öffnet genau diese Stelle – Ausschnitt des Verlaufs, „Weggeschnittenes anhören“ (mit 1 s Vor- bzw. Nachlauf), „Nachher anhören“, verschieben um 0,1 s oder 1 s
! Stille & Lautstärke: Übernommene oder abgelehnte Vorschläge kamen nach dem Umbenennen oder Verschieben von Dateien wieder als offen – die Entscheidungen und Messwerte gingen dabei verloren. Sie ziehen jetzt mit (Smartphone und PC, auch bei Umbenennungen vom anderen Gerät)
! Stille & Lautstärke: „Übernehmen“ bei einem Lied ohne Schnitt wurde nicht gemerkt – jetzt schon
* Stille & Lautstärke am Smartphone: Einstellungen, Filter und Knöpfe scrollen mit der Liste – der ganze Bildschirm bleibt für die Lieder
+ Duplikate: Eindeutig gleiche Lieder (gleicher Klang) stehen dauerhaft in der Glocke, mit Punkt am Symbol. „Ansehen“ öffnet Duplikate gleich gefiltert auf „Eindeutig gleich“. Gesucht wird im Hintergrund nach dem Start und nach neuen Klang-IDs (Smartphone und PC)
+ Gesamtübersicht „Stand der Bibliothek“ (Smartphone: Hintergrund-Analyse, PC: Klang & Suche): je Aufgabe ✓ fertig, „läuft · X von Y“ oder offen – für beide Geräte nebeneinander
+ Bibliothek vergleichen (Synchronisation, Smartphone und PC): welche Lieder nur auf einem Gerät stehen und warum – gesperrt, noch nicht übertragen, vom Medienspeicher nicht eingelesen, Konfliktkopie, zusätzlicher PC-Ordner, außerhalb des Sync-Ordners

## Update 89 · 07.12.2026
! PC › Klang & Suche › Genres: „6121 von 5121 Liedern mit Genre“ – gezählt wurden auch alte Einträge umbenannter oder gelöschter Dateien. Jetzt nur Lieder, die es im Musikordner gibt
! PC-Genres: Lieder mit von Hand gesetzten Genres galten als „noch offen“ („5120 von 5121 geprüft“), wurden aber nie gesucht – sie zählen jetzt als geprüft
* PC-Genres: Ist nichts offen, steht „Nichts offen – alle Lieder sind schon geprüft“ statt „0 Lieder geprüft, 0 neue Genres“

## Update 88 · 07.12.2026
! Schlagwörter warten nicht mehr auf die Genre-Suche: Am PC blieb „Wartet auf die Genre-Suche“ stehen, solange auch nur ein Lied ohne Genre-Antwort offen war – also oft für immer. Jetzt laufen beide nebeneinander (Smartphone und PC) und wechseln sich bei den Anfragen ab
! MusicBrainz zählt pro Internetanschluss (höchstens 1 Anfrage je Sekunde, sonst wird alles abgelehnt). Suchten Smartphone und PC im selben WLAN gleichzeitig, lehnte MusicBrainz beide ab – das kann „0 gefunden“ erklärt haben. Jetzt wartet das Smartphone, solange der PC sucht, und übernimmt dessen Ergebnisse; die Anzeige sagt das
! Smartphone-Genres: Eine abgelehnte Anfrage (z. B. HTTP 403) galt als „nichts gefunden“ – jetzt als „keine Antwort“ (wird nachgeholt). Lieder ohne Genre werden einmalig neu gesucht. Fehlergründe stehen im Protokoll
! Player am Smartphone: Nach dem Speichern des Namensvorschlags (Diskette) verschwindet die Leiste sofort. Vorher blieb sie stehen, bis man das Lied wechselte – der Medienspeicher gibt umbenannten Dateien eine neue Kennung, die laufende Warteschlange kannte nur die alte. Jetzt wird alt → neu zugeordnet (Anzeige, Titel in der Warteschlange, spätere Wiedergabe)
! Namensvorschlag mit Hausstempel („~2“) und anschließendem Verschieben in den Interpreten-Ordner nutzt den tatsächlichen neuen Dateinamen

## Update 87 · 06.12.2026
! Klang-IDs wirklich geteilt: Bisher legte der PC seine Klang-IDs erst am Ende in den Sync-Ordner, und vom Smartphone übernahm der PC gar keine – beide rechneten weitgehend doppelt. Jetzt legen beide alle 50 Lieder ab und übernehmen, was das andere schon hat (Smartphone von hinten, PC von vorn – sie treffen sich in der Mitte)
* Klangprofile und Genres ebenso laufend geteilt (alle 50 bzw. 25 Lieder); neu: „gesucht, nichts gefunden“ wird mitgeteilt, damit das andere Gerät diese Lieder nicht nochmal sucht
+ Gemeinsame Anzeige: Laufen Klang-IDs oder Klangprofile auf beiden Geräten, zeigen Glocke (PC) und Hintergrund-Analyse (Smartphone) den gemeinsamen Stand – „noch etwa …“ und wie viel jedes Gerät berechnet bzw. übernommen hat. Die Geräte funktionieren weiterhin auch allein; beim nächsten Abgleich wird übernommen, was fehlt
! PC-Genres: Eine abgelehnte Anfrage (z. B. HTTP 403 oder ein Serverfehler) galt bisher als „nichts gefunden“ – das Lied war dann für immer „geprüft“. Jetzt zählt sie als „keine Antwort“; Lieder ohne Genre werden einmalig neu gesucht
! PC-Genres: Beim Warten zwischen zwei Anfragen (1 je Sekunde) war ein Teil der App gesperrt – das konnte die Oberfläche stocken lassen
* PC-Genres: Anzeige aufgeschlüsselt (aus der Datei / aus dem Netz / vom Smartphone / nichts gefunden / ohne Antwort), Hinweis, wenn die Internetsuche ausgesetzt ist; Grund steht im Protokoll

## Update 86 · 06.12.2026
+ Vorschläge und Songradio hören jetzt den Klang mit: Für jedes Lied misst die App Tempo, Energie, Helligkeit und wie deutlich der Takt ist (Klangprofil). Vorgeschlagen wird, was auch so klingt wie das, was gerade lief – nicht nur, was dasselbe Genre hat
+ Sanftere Übergänge: Das nächste Lied wird auch danach ausgesucht, ob es zum vorigen passt (keine harten Sprünge von ruhig zu laut)
+ Vorschläge lernen aus Zustimmung: Vorschläge, die du nicht überspringst, prägen den Geschmack mit und kommen selbst etwas öfter; übernimmst du sie in die Playlist, zählt das ohnehin
+ Smartphone und PC ergänzen sich: Hörverlauf (gehört, übersprungen, gepasste Vorschläge) und Klangprofile werden über den Sync-Ordner geteilt. Was du am PC hörst, kennen nach dem Abgleich auch die Vorschläge am Smartphone – und umgekehrt. Jedes Lied wird nur auf einem Gerät gemessen, das andere übernimmt es
+ Hintergrund-Analyse: neue Zeile „Klangprofile (Vorschläge)“ mit Fortschritt (Smartphone und PC); neue Lieder bekommen ihr Profil gleich mit der Klang-ID, ohne zusätzlichen Aufwand

## Update 85 · 06.12.2026
+ Hörbücher: weiterhören, wo du aufgehört hast – Kapitel und Stelle werden beim Pausieren, beim Kapitelwechsel und alle paar Sekunden gemerkt (auch wenn die App plötzlich geschlossen wird). „Weiterhören · Kapitel 3/12 · 1:23:45“ in der Hörbuch-Liste und auf der Hörbuch-Seite, „Von vorne“ daneben und im Menü. Gilt beim Abspielen über den Play-Knopf, beim Antippen des Kapitels, über die Kopfhörertaste, in Android Auto und am PC; Smartphone und PC gleichen den Stand über den Sync-Ordner ab (das Neuere gilt)
+ Android Auto: Reiter Bibliothek, Playlists und Hörbücher (Interpreten entfallen); Playlists und Hörbücher als Kacheln mit Bild, Hörbücher mit Fortschritt und „Weiterhören“ ganz oben
+ Android Auto: eigene Tasten im Player – Herz, Zufall, Wiederholen (Aus / Liste / Lied / Nur dieses Lied), Songradio; bei Vorschlägen „Nicht mehr vorschlagen“ statt Zufall/Wiederholen. Funktioniert auch, wenn die App nicht geöffnet ist
+ Sprachbefehle: „Hörbuch weiterhören“ startet das zuletzt gehörte Hörbuch an der gemerkten Stelle; ein Hörbuch beim Namen genannt beginnt ebenfalls dort
+ Gleicher Liedname im selben Ordner (z. B. gleicher Titel von zwei Interpreten): die Datei heißt dann „Titel ~2“ – der Zusatz ist in der App überall unsichtbar (Anzeige, Suche, Songtexte, Vorschläge, PC). Statt „Name schon vergeben“ wird jetzt umbenannt; wird der Name später frei, schlägt Aufräumen vor, den Zusatz wieder zu entfernen
+ Namen übernehmen (viele auf einmal): Fortschritt mit Zähler und Schritt („Dateien werden umbenannt … 812 / 1800“), die Bedienung ist so lange gesperrt; gilt für jedes Umbenennen ab 30 Liedern
! Namen übernehmen bei sehr vielen Liedern: Interpreten werden in einem Schritt gespeichert und der Medienspeicher in Blöcken aktualisiert – vorher wirkte die App minutenlang hängend
! Am Smartphone gelöschte Playlists kommen am PC nicht mehr zurück (und umgekehrt): Löschungen werden mit Zeitpunkt im Sync-Ordner vermerkt; eine Playlist-Datei, die älter ist als die Löschung, wird entfernt. Wurde sie nach der Löschung noch geändert, bleibt sie (das Neuere gilt)
* Namen & Interpreten: Filter als kompakte Leiste mit Symbolen und Anzahl (Sicher / Prüfen / Alle) und Sortier-Knopf „%“ – passt auch auf schmale Smartphones

## Update 84 · 06.12.2026
! PC und Smartphone zeigen nach dem Verbinden dasselbe Lied: Spielt beim Verbinden nur der PC, übernimmt das Smartphone jetzt zuverlässig seinen Stand – bisher scheiterte das, wenn die Liederliste des Smartphones noch nicht geladen war, und wurde nie nachgeholt. Startet der PC später selbst, während das Smartphone still ist, übernimmt es ebenfalls
! PC: Herz beim laufenden Lied zeigt den richtigen Stand, wenn das Smartphone die Wiedergabe führt – das Smartphone entscheidet (es führt die Lieblingssongs); bisher zeigte das Herz das Smartphone, geändert wurde aber die Datei am PC
* PC: Meldungen schweben als Einblendung über der Player-Leiste (keine eigene Zeile mehr, nichts verrutscht); „Zu Lieblingssongs hinzugefügt“ mit „Öffnen“ und „Rückgängig“

## Update 83 · 06.12.2026
! Playlist-Sortierung: Lieblingssongs ganz oben, dann die fixierten, dann der Rest – fixierte und Rest jeweils nach der gewählten Sortierung (z. B. „Zuletzt gehört“); nie gehörte nach „zuletzt hinzugefügt“ statt alphabetisch (PC, auch Hörbücher)
! PC „Zu Playlist hinzufügen“: wieder wie am Smartphone – fixierte zuerst, dann zuletzt hinzugefügt (statt alphabetisch)
+ Interpret sicherer erkennen (Smartphone und PC, gilt in der App sofort, die Datei bleibt bis „Übernehmen“): YouTube-Kanal-Namen („johnlegendVEVO“, „… - Topic“, „…Official“) werden zum echten Interpreten, „Interpret - Titel“ im Namen wird aufgelöst, gleiche Interpreten in anderer Schreibweise zusammengeführt – abgeglichen mit den Interpreten deiner Bibliothek
+ Interpret gegenprüfen (Hintergrund-Analyse): je Lied bei MusicBrainz nach Titel und Länge – bestätigt den Interpreten oder schlägt einen anderen vor; Lieder ohne bzw. mit unsicherem Interpreten bekommen bei eindeutigem Treffer gleich den richtigen. Unsichere zuerst; der PC übernimmt die Ergebnisse über den Sync-Ordner
+ Aufräumen › „Namen & Interpreten übernehmen“: jeder Vorschlag mit Sicherheit in % und Grund; Filter „Sicher“ (ab 90 %) / „Prüfen“ / „Alle“, Sortierung nach %, „Alle sicheren übernehmen“; Übernehmen benennt die Datei um und ordnet den erkannten Interpreten fest zu
* Songtexte: findet die Suche mit Interpret nichts, sucht sie nur nach dem Titel – Treffer nur bei gleichem Titel und Länge auf 3 s genau (hilft bei falschem Interpreten)
* Ändert sich der Interpret eines Liedes, werden nur dessen Genres (wenn bisher nichts gefunden), Schlagwörter und Songtext neu gesucht – nicht die ganze Bibliothek

## Update 82 · 06.12.2026
* Vorschläge neu (Smartphone und PC, „Danach ähnliche Musik“ und Songradio): Punkte aus Genres und Schlagwörtern (seltene zählen mehr als „Pop“), deinen Playlists (Lieder und Interpreten, die du zusammen sammelst) und deinem Hörverhalten (was du in derselben Sitzung hörst, oft gehört, Favoriten); oft übersprungene, abgelehnte und gerade erst gehörte Lieder seltener; unter den Besten wird gelost, höchstens 2 je Interpret. Die ganze Liste prägt den Geschmack mit, nicht nur die letzten 5 Lieder
* Vorschläge rechnen im Hintergrund – die Wiedergabe stockt beim Anhängen nicht
+ Songradio als eigene Seite (appinterne Playlist): ~50 Lieder, durchscrollen, antippen, abspielen, mischen, „Neu erzeugen“ und „Als Playlist speichern“; öffnet sich beim Start des Songradios
+ Zuletzt gehört: oben im Playlist- und Hörbücher-Reiter die letzten Listen (Playlists, Songradios, Interpreten-Radios; am Smartphone auch Alben, Interpreten, Genres), „Alle“ zeigt den ganzen Verlauf mit den zuletzt gehörten Liedern; bleibt nach einem Neustart erhalten
+ Playlists und Hörbücher: Sortierung „Zuletzt gehört“ (neuer Standard), fixierte und Lieblingssongs bleiben oben; am PC zählt auch, was am Smartphone gehört wurde

## Update 81 · 06.12.2026
* Bearbeiten vereinfacht (Smartphone und PC): Im Liedmenü gibt es nur noch „Bearbeiten …“ – eine Ansicht mit Cover, Dateiname (mit Vorschlag), Interpret, Album, Genres und Schlagwörtern. Die Einzelpunkte (Interpret zuordnen, Album, Genres, Schlagwörter, Cover ändern, Name übernehmen) sind aus dem Menü raus
* Großer Player: Der orange Knopf am Cover und das Tippen aufs Genre öffnen dieselbe Bearbeiten-Ansicht
* Smartphone: Album lässt sich jetzt auch in der Bearbeiten-Ansicht ändern (leer = ohne Album); „Lautstärke angleichen“ steht unter „Dieses Lied“
* Für mehrere markierte Lieder sowie für Alben und Interpreten bleiben die Sammel-Aktionen (Interpret, Genres, Cover) erhalten

## Update 80 · 06.12.2026
+ Smartphone: Hintergrund-Analyse (Optionen › Hintergrund-Analyse) – Klang-IDs, Genres und Schlagwörter laufen auch bei geschlossener App weiter, mit Fortschritt und „Pause“ in der Benachrichtigung; ist alles fertig, kurze Meldung und der Dienst beendet sich selbst. Schalter „Im Hintergrund analysieren“ und „Nur beim Laden“
* Smartphone: Musik geht vor – die rechenintensiven Klang-IDs pausieren, solange du die App bedienst, und laufen weiter, sobald du nur hörst
* Smartphone: Speichern der Daten gebündelt im Hintergrund statt bei jeder Kleinigkeit auf dem Haupt-Thread – Herz, Playlists und Genres bremsen die Bedienung nicht mehr
+ PC: „Hintergrundaufgaben“ (Glocke und Optionen › Klang & Suche) – Einlesen, Klang-IDs, Genres, Schlagwörter, Stille & Lautstärke mit Fortschritt und gemeinsamer Pause
! Synchronisation wartet nicht mehr endlos: Anfrage unbestätigt → nach 1 Minute „Nicht bestätigt – abgebrochen“ (der PC wartet jetzt so lange, wie das Smartphone fragt); 2 Minuten ohne Verbindung oder 3 Minuten ohne Fortschritt → Abbruch mit Meldung; der Eingang hält die Synchronisation höchstens 2 Minuten auf
+ PC: Warnung oben, wenn der mit dem Smartphone geteilte Ordner fehlt (z. B. aus Versehen gelöscht) – der Abgleich ist dann angehalten, auf dem Smartphone wird nichts gelöscht
* PC Musikordner: mit Syncthing steht der geteilte Ordner oben („mit Smartphone geteilt“), weitere Ordner tragen „nur am PC“

## Update 79 · 06.12.2026
+ PC: Namensvorschläge entstehen jetzt am PC selbst – gleiche Logik wie am Smartphone (Tracknummern, Interpret vorne, „Interpret - Album - 01 - Titel“, eigene Streichwörter des Smartphones); ist das Smartphone verbunden, gilt dessen Vorschlag. Am Smartphone selbst benannte Lieder bekommen auch am PC keinen Vorschlag
! PC: Bearbeiten im ⋮-Menü und Herz/Sperren in den Listen gehen ohne Smartphone – es reicht, dass das Lied auf dem PC liegt
+ Protokoll (Log) auf beiden Geräten: schreibt Start, Verbindung, Synchronisation, Meldungen, Fehler und Abstürze mit; ältere Einträge werden überschrieben (höchstens ~2 MB). Herunterladen unter Update – legt das eigene und das Protokoll des anderen Geräts als zwei Dateien in „Downloads“ ab
! Smartphone: Viele Lieder auf einmal aus einer Playlist entfernen hängt nicht mehr – einmal speichern statt je Lied
* Glocke am Smartphone: blinkt nur noch bei Arbeit mit verbundenem PC, nicht beim bloßen Durchsehen des eigenen Ordners; das Sync-Symbol dreht sich nur mit Verbindung
* Glocke am PC: roter Punkt blinkt nur bei Arbeit mit dem Smartphone; eigene Hintergrundarbeit (Einlesen, Klang-IDs, Genres, Anpassungen) zeigt nur ein kleines Drehsymbol

## Update 78 · 04.12.2026
! Player: Beim Umschalten auf den PC wird die Wiedergabe am Smartphone jetzt wirklich angehalten; übernimmt der PC nicht, spielt das Smartphone selbst weiter
! Verbindung: Ein unvollständiger Stand oder ein einzelner Fehlversuch gilt nicht mehr als Trennung oder Versionskonflikt
* Automatische Synchronisation läuft nur, wenn sie auf beiden Geräten an ist; Prüfung etwa jede Minute
* Anpassungen: Nur echte Unterschiede gelten als Konflikt, kleine Messabweichungen nicht mehr
* Genres: Stand „x von y geprüft“, „Fehlende prüfen“, letzte Zusammenfassung bleibt sichtbar; Genres und Klang-IDs in gleicher Reihenfolge auf beiden Geräten
* Erweiterte Textsuche: Fortschritt zählt über alle Schlagwörter, nach Pausen automatischer Neuversuch
* Einheitliche Sprache: „Smartphone“, keine Vergleiche zwischen den Geräten
+ Übertragungsprotokoll (Glocke am Smartphone, Aktivität am PC): zeigt, wie viele Klang-IDs, Genres, Schlagwörter, Anpassungen, Lied-Angaben, Playlists und Dateien übernommen wurden
+ Erweiterte Textsuche: „Fehlende holen“ und „Alles neu holen …“ (mit Rückfrage); Stand „x von y geprüft“
* Glocke: gleiche Meldungen werden nicht wiederholt, Routinemeldungen entfallen, Verlauf kürzer
* PC: „Dateiabgleich“ in der Aktivität unterscheidet Geräteverbindung und Syncthing; Optionen-Kacheln größer, „Stille und Lautstärke“ vollständig lesbar
+ Synchronisations-Anfrage vom anderen Gerät erscheint als großer Dialog in der Mitte (mit „Jetzt synchronisieren“ / „Nicht jetzt“), bleibt 55 Sekunden stehen
+ Aufräumen: Dateinamen und Alben mit Cover, Interpret, Album, Playlists und Hörprobe (Start/Stopp); Alben per Wischen entscheiden (rechts behalten, links zusammenführen bzw. lösen)
+ Alben prüfen: Einzelansicht (Karten zum Weiterwischen) neben der Liste
! Nach dem Abgleich meldet die Aktivität kein falsches „Smartphone nicht verbunden“ mehr; die Rückfall-Kontrolle beim Umschalten auf den PC greift nur noch direkt nach der Übergabe
+ PC: „Datei bearbeiten …“ ist jetzt der große Dialog: Cover (zum Ändern antippen), Dateiname mit Vorschlag zum Übernehmen, Interpret, ein oder mehrere Alben („Weiteres Album“), „In Interpreten-Ordner verschieben“ und eine Bestätigung vor dem Speichern
+ PC: Ein Lied kann in mehreren Alben stehen; die Albumansicht zeigt es in jedem davon
* PC: Beim Überfahren des Verbindungspunkts oben links stehen Verbindung, Wiedergabe und Synchronisation getrennt
* Aufräumen und Alben prüfen rechnen im Hintergrund, Ergebnisse erscheinen nach und nach mit Fortschrittsbalken
* Stille und Lautstärke (Smartphone): Einstellungen einklappbar, die Liste ist wieder scrollbar
* Glocke und Aktivität: farbige Statuskarte (Verbunden / Synchronisation verfügbar) ganz oben, verständlichere Texte

## Update 77 · 03.12.2026
+ Erweiterte Textsuche (Handy: Optionen › Genres, PC: Optionen › Abgleich › Genres): unsichtbare Schlagwörter zu Interpreten und Alben für die Suche („Soundtrack“, Filmtitel, Stimmungen; Deutsch = Englisch). Quellen einzeln zuschaltbar: MusicBrainz, Deezer, iTunes-Katalog (ohne iTunes-Programm), Wikipedia (Filmtitel bei Soundtracks), Last.fm (kostenloser Schlüssel, Anleitung in der App). Eigene Schlagwörter je Album: Menü › Bearbeiten › Schlagwörter. Alles wird zwischen Handy und PC geteilt (Sync-Ordner; mit Schnell-Sync sofort), jedes Gerät übernimmt, was dem anderen fehlt
+ Suche findet jetzt auch über Album (Handy) und Genre (PC); am PC zusätzlich Genre-Treffer als Chips
+ PC: Spalte „Genre“ in allen Listen; Klick auf ein Genre öffnet es
+ PC: Aktionsmenü hat „Löschen …“ (mit Rückfrage, Windows-Papierkorb, geht per Sync auch vom Handy)
+ PC: „Neue Lieder“ mit sichtbarem Knopf „Alle: Passt so“
* PC-Optionen: große Symbole statt Textreitern (Kurzinfo beim Darüberfahren); „Klang-IDs & Genres“ heißt jetzt „Klang & Suche“
* PC: Profil › Update sucht und installiert direkt
* PC: Stille & Lautstärke – der Kopfbereich klappt beim Scrollen ein; Griff darunter anklicken oder mit der Maus hoch-/runterschieben
* Erweiterte Textsuche (Handy und PC): kurze Beschreibungen, Details im ⓘ; fehlt der Last.fm-Schlüssel, wird das Feld rot
+ Automatisch erkannte Genres werden zwischen Handy und PC geteilt (Sync-Ordner, mit Schnell-Sync sofort): was ein Gerät gefunden hat, übernimmt das andere und sucht es nicht noch einmal. Die Schlagwörter der Textsuche starten erst, wenn die Genre-Suche fertig ist; ihr Status steht sichtbar in den Optionen
+ Schneller: Genres werden zuerst pro Interpret geholt (eine Anfrage für alle seine Lieder), Schlagwörter holen MusicBrainz und die übrigen Quellen gleichzeitig; Handy arbeitet von hinten, PC von vorn – beide teilen sich die Arbeit und treffen sich in der Mitte
! Handy: App komplett schließen (aus der Übersicht wischen) beendet jetzt auch die Verbindung zum PC (außer das Handy steuert gerade den PC)

## Update 76 · 03.12.2026
! PC: Chinesische/japanische/koreanische Titel, Interpreten und Alben (und daraus entstehende Ordnernamen) erscheinen nicht mehr als „å›žå®¶“: MP3-Tags werden direkt aus den Bytes gelesen (UTF-8 erkannt); die PC-Bibliothek wird beim ersten Start neu eingelesen
! PC: „Datei im Ordner zeigen“ öffnet den Ordner mit markierter Datei (statt Dokumente)
! PC: Der Eingang wird nicht mehr von selbst eingepflegt. Erst wird die Version von Handy und PC geprüft (bei Unterschied wartet der Eingang), dann fragt ein Fenster „Eingang übernehmen?“ – „Lass mal“ lässt alles unverändert (bis zum nächsten Start oder bis du von Hand „Sync“ drückst)
* PC: Höranzahl aktualisiert sich schneller (Speichern im Hintergrund)

## Update 75 · 03.12.2026
! Duplikate: Die Klang-ID entscheidet. Haben zwei Lieder eine Klang-ID und die weicht deutlich ab (z. B. „Szene 1“ und „Szene 5“ mit gleicher Länge und Größe), werden sie nicht mehr als Duplikat gruppiert, auch wenn Name, Länge oder Größe passen. Ohne Klang-ID gilt: unterschiedliche Remix-/Live-/Acoustic-/Extended-Vermerke (auch verschiedene Remixer) bedeuten eine andere Version
+ „Passt so – alle behalten“ (Handy und PC): die Gruppe wird dauerhaft nicht mehr gezeigt (am PC Filter „Passt so“ zum Zurückholen); ersetzt „Getrennt lassen“, das am PC wirkungslos war
+ PC-Duplikate: Versionen per Klick/Haken auswählen (eine, mehrere, alle), Knopf „N behalten, M löschen“; Vorauswahl ist die Empfehlung; unsichere Gruppen mit ⚠

## Update 74 · 03.12.2026
+ Ein Player, solange Handy und PC verbunden sind: wer zuletzt startet, gilt – der andere pausiert, und beide zeigen und steuern denselben Stand (ohne Meldung)
+ Beim Verbinden gleichen sie sich still ab: spielt der PC, erscheint am Handy sofort der Mini-Player mit der richtigen Stelle (Play/Pause, Weiter gehen); spielt das Handy, zeigt und steuert der PC es
+ Ausgabe „Automatisch“: Bluetooth-Gerät oder Kopfhörer verbunden → dort; sonst der PC (wenn verbunden); zuletzt das Handy selbst. Von Hand gewählte Ausgabe bleibt unverändert
! Musik, die am PC weiterlief, obwohl nichts mehr spielen sollte (nicht stoppbar bis zum Beenden der App), wird jetzt nach kurzer Zeit automatisch angehalten
! Lieder, die es nur am PC gibt, starten beim Klick am PC jetzt hier, statt ins Leere ans Handy zu gehen

## Update 73 · 03.12.2026
+ Duplikate am PC im Look des Eingangs: je Gruppe die Versionen groß nebeneinander (Cover, ▶ Probehören, Qualitätsbalken, Angaben), empfohlene Version orange, Filter mit Anzahl (eindeutig / sehr wahrscheinlich / ähnlich), „Empfehlung für alle“, „Stattdessen diese behalten“, „Getrennt lassen“ (wird gemerkt)
+ Schalter „Stille überspringen“, „Lautstärke angleichen“, „Gesperrte ignorieren“ gelten auf PC und Handy gleich: Änderung am einen Gerät fragt am anderen nach („Übernehmen / Meine behalten“); „Einstellungen automatisch übernehmen“ macht es ohne Nachfrage (wird selbst auch abgeglichen)
+ Warnung vor dem Ausschalten von Stille überspringen / Lautstärke angleichen (gilt dann auf allen Geräten, Schnitte bleiben gespeichert)
+ Songtext-Suche gründlicher: Titel ohne Zusätze („Remastered“, „Live“, „feat.“), freie Suche, notfalls reiner Text ohne Zeiten
* Handy-Optionen sortiert: Design (Farben, Listengröße, Album anzeigen, Vorschau der Liederzeile, Songtext im Player), neue Seiten „Wiedergabe“ und „Genres“, „Schnell-Speichern verschiebt“ unter Aufräumen, Entwickleroptionen nur noch mit „Bearbeiten im Jam“ (alles auf Deutsch)
! Genre-Suche am PC: ein kurzer Server-Aussetzer (MusicBrainz 503/Zeitüberschreitung) galt als „keine Verbindung“, brach den Durchgang ab und ließ „noch nie durchsucht“ stehen. Jetzt bis zu 3 Versuche mit Pause, betroffene Lieder werden nicht als geprüft gezählt und beim nächsten „Neue Lieder prüfen“ nachgeholt

## Update 72 · 03.12.2026
* Stille & Lautstärke am Handy wie am PC: Schalter (Stille überspringen, Lautstärke angleichen, Gesperrte ignorieren) und Messstand stehen immer oben, nur die Feineinstellung ist einklappbar
+ „Neue Lieder automatisch im Hintergrund messen“ (Handy), startet nach dem Laden der Bibliothek

## Update 71 · 03.12.2026
+ Stille & Lautstärke (PC und Handy gleich): eine Übersicht mit Spalten Anfang/Ende bzw. Lautheit/Änderung, Sortieren per Klick, Filter (Anfang/Ende geändert oder nicht, Quelle automatisch/von Hand, Suche), „Alle übernehmen“ nur für die gefilterten Lieder, Häkchen je Lied, „Gesperrte ignorieren“ (gilt auf beiden Geräten)
+ Hörprobe nur mit der angezeigten Liste: kein Zufall, keine Vorschläge, „Weiter“ spielt das nächste Lied der Liste; Vorher (Original) / Nachher (angepasst)
+ Feinschnitt je Lied mit Lautstärke-Verlauf: Anfang, Ende und Lautstärke per Regler (±0,1 s), Anfang/Ende/Nachher/Original anhören; auch ohne Messung für jedes Lied
+ Schnitte und Lautstärke werden zwischen PC und Handy abgeglichen (Datei .musikplayer/<Gerät>.cut): was am einen Gerät festgelegt wird, gilt am anderen, ohne dort nochmal zu messen. Ändern beide dasselbe Lied verschieden, erscheint ein Hinweis mit „PC behalten“ / „Handy übernehmen“
+ PC: „Stille & Lautstärke“ nutzt das ganze Fenster – oben Schalter und Messstand, darunter gleich die Liste; Feineinstellung einklappbar
+ PC: neuer Reiter „Duplikate“ (Klang-ID, Name, Größe, Länge; Stufen, Empfehlung, Hörprobe, Löschen in den Papierkorb)
+ Handy: „Aufräumen“ bündelt Interpreten & Ordner, Einsortieren, Dateinamen, Alben prüfen, Duplikate und das Gesamtpaket – mit Einschätzung, wie viel jeweils zu tun ist
+ Duplikate (Handy): erkennen auch am Klang (Klang-ID); Stufen „eindeutig gleich“ / „sehr wahrscheinlich“ / „ähnlich“ mit Prozent, sortiert nach Sicherheit; Empfehlung „behalten“ nach Qualität (kbit/s) und sauberen Angaben, mit Begründung
* Alben prüfen: Alben, die sich nur durch Volume/Teil/Part/CD/römische Zahlen unterscheiden, werden nicht mehr zum Zusammenführen vorgeschlagen; Vergleich nebeneinander mit Covern, aufklappbaren Titeln, Übereinstimmung in % und Wahl, welcher Name bleibt
! Spielt der PC und das Handy ist gesperrt: Sperrbildschirm und Benachrichtigung zeigen jetzt den echten Stand (Spielt/Pause, Position), Lautstärketasten steuern den PC, „Abspielen“ startet nicht mehr das Handy
! Handy: Tippen auf das rote ⚠ bei Namensvorschlägen erklärt, was es bedeutet
* Handy + PC: Keine Info-Leiste mehr oben (Status steht in der Glocke); nur eine Sync-Anfrage der Gegenseite erscheint noch kurz. Anfragen laufen nach ca. 8–10 s ohne Antwort ab
* Handy: Optionen merken die Scroll-Position beim Zurückkommen aus einer Unterseite; eingeklappte Listenköpfe bleiben eingeklappt
+ PC: Profilbild-Menü › „Update“ öffnet die Update-Seite und sucht sofort

## Update 69 · 03.12.2026
+ PC: Stille überspringen und Lautstärke angleichen beim Abspielen (Dateien bleiben unverändert) – Optionen › „Stille & Lautstärke“: Schalter, Feineinstellung (Empfindlichkeit, Vorlauf, Nachlauf, Ziel-Lautheit), Messung der Bibliothek im Hintergrund (Fortschritt in der Glocke) und zwei Unterreiter „Stille“ und „Lautstärke“ mit allen Liedern, die angepasst würden – Häkchen je Lied zum Ausnehmen
! Handy ↔ PC: Gibt der PC die Musik aus, hält das Handy jetzt CPU und WLAN wach (auch bei gesperrtem Bildschirm) und gibt erst nach 30 s ohne Lebenszeichen auf (vorher 12 s) – die Verbindung reißt nicht mehr so schnell ab
! Nur ein Player: Spielen Handy und PC gleichzeitig (z. B. nach einem Verbindungsabbruch), gewinnt der, der zuletzt auf Abspielen gedrückt hat – der andere pausiert und meldet es
* Handy: Schnellerer Start – die zuletzt gespeicherte Bibliothek erscheint sofort, die Medien-Datenbank wird danach im Hintergrund gelesen und gleicht nur Abweichungen ab
! Cover ändern: Neue Treffer kommen nur noch hinten dran – schon sichtbare Cover springen nicht mehr weg, wenn weitere Quellen antworten
! Cover ändern: Fenster passt sich der Bildschirmhöhe an und lässt sich scrollen (nichts mehr abgeschnitten)
+ Cover ändern: „Bilder im Internet“ öffnet die Bildersuche direkt in der App – Bild lange drücken → „Verwenden“, fertig (kein Herunterladen und Zurückgehen mehr)
! Synchronisation ohne PC: „Jetzt synchronisieren“ startete früher auch ohne Verbindung (die Rückfrage an den PC wurde übersprungen, dann ~70 s Warten bis zum Abbruch). Jetzt klopft die App im Hintergrund alle paar Sekunden beim PC an; nur wenn er antwortet, ist Synchronisation möglich – am Handy und am PC (auch „Synchronisation verfügbar“ erscheint nur dann)
! „2 neue Lieder“ kam immer wieder: Dateien im Sync-Ordner, die die Medien-Datenbank nicht aufnimmt, wurden bei jedem Einlesen erneut als neu gezählt. Jetzt werden sie einmal verworfen (steht im Verlauf) und nicht mehr gemeldet
+ Handy: Obere Leiste wie am PC – links Verbindungspunkt (grün = PC antwortet) mit PC-Name, rechts Glocke, Synchronisation (grau und gesperrt ohne Verbindung, dreht sich beim Synchronisieren) und Profil
+ Handy: Glocke zeigt Verbindung, was gerade läuft, Auslöser von „Synchronisation verfügbar“ (Handy/PC), Ergebnis mit Protokoll, Eingang am PC und den Verlauf der letzten 30 Vorgänge
- Handy: Eintrag „Synchronisation“ aus den Optionen entfernt – die Einstellungen erreicht man über die Glocke (Knopf „Einstellungen“)
! Playlists/Alben: Kopf wird in allen Listen beim Scrollen kleiner (vorher nur ab 14 Liedern)
! Lieder in der Playlist verschieben: Liste springt nach dem Loslassen nicht mehr zurück (stabile Zeilen-Schlüssel, aktuelle Positionen beim zweiten Verschieben)
* Lieder verschieben: Automatisches Scrollen wie bei Spotify – in der Randzone oben/unten, je näher am Rand desto schneller, ganz am Rand am schnellsten; die Liste sortiert dabei laufend mit

## Update 68 · 03.12.2026
+ PC: Genres am PC finden und zuordnen (Datei-Tag → MusicBrainz → Interpret), wie am Handy; Optionen › „Klang-IDs & Genres“: „Neue Lieder prüfen“ (nur noch nie geprüfte), „Alle neu durchsuchen“, Schalter für automatisch im Hintergrund (nach dem ersten kompletten Durchgang), Stand und letzter Durchgang werden gespeichert; selbst gesetzte Genres bleiben immer unangetastet; Fortschritt und Ergebnis stehen in der Glocke
* PC: Reiter „Klang-IDs“ heißt jetzt „Klang-IDs & Genres“ (Klang-IDs mit „Nochmal versuchen“ unverändert)
+ PC: Empfehlungen im großen Player mit zusätzlichen Reihen „Alben für dich“ und „Deine Playlists“; jede Reihe mit „Mehr ansehen“ (zeigt alle als Raster)
+ Handy: „N neue Lieder vom PC“ – Antippen der Meldung öffnet „Neue Lieder“ mit der Liste
- Noch nicht: Stille überspringen, Schneiden und Normalisieren im Bearbeitungsmodus am PC (kommt in einer der nächsten Versionen); mehrere Profile bleiben auf der Zukunftsliste

## Update 67 · 03.12.2026
! „Synchronisation verfügbar“ meldet sich nur noch bei Grundlegendem: Lieder hinzugefügt/gelöscht/umbenannt und Playlist-Dateien – nicht mehr bei Hören, Songtexten, Covern oder Tags
! PC: Seitenleisten lassen sich sauber ziehen (sprangen vorher zurück)
* PC: Öffnet maximiert
* PC: Linke Liste mit Zwischenüberschriften „Playlists“ und „Hörbücher“ (Hörbücher getrennt danach), Reihenfolge wie am Handy (Lieblingssongs, Fixierte, Rest), Stecknadel bei fixierten

## Update 66 · 03.12.2026
+ PC: Seitenleisten links und rechts mit der Maus stufenlos ziehbar (ganz zu · nur Symbole · mit Namen), Pfeil am Rand klappt um; Strg + Mausrad ändert die Anzeige-Größe überall
+ PC: Rechte Leiste mit dem laufenden Lied (Cover, Titel, Interpret, Album, Genre, Herz, Playlist) und der Warteschlange; läuft nichts, kommen Empfehlungen – nicht im großen Player
+ PC: Großer Player ohne Seitenleisten (Knopf oben rechts im Player); Empfehlungen mit Leiste zum Ziehen, das letzte Lied wird nicht mehr abgeschnitten, größere Kacheln
+ PC: Mehrfachauswahl bei Liedern, Interpreten, Alben, Genres, Playlists und Hörbüchern (Strg/Umschalt + Klick oder Kreis oben links) mit Leiste: Als Nächstes, Warteschlange, Zur Playlist, Favorit
+ PC: Interpreten, Alben, Genres jetzt auch als Liste (wie Bibliothek, Playlists, Hörbücher); Genre-Kacheln doppelt so groß mit Cover als Hintergrund
+ PC: Seitenleiste zeigt auch Hörbücher, größere Bilder
+ PC: Oben: Bearbeitungsmodus-Stift (neben der Glocke, mit Hinweis beim Darüberfahren und Meldung), Glocke ohne Drehen – roter Punkt blinkt, solange etwas läuft (Sync, Klang-IDs, Eingang); das Sync-Symbol dreht sich beim Synchronisieren, ist orange wenn Synchronisation möglich ist, sonst grau; „Synchronisation verfügbar“, läuft und Ergebnis stehen in der Glocke
* PC: Optionen in Reitern: Dieser PC · Design · Synchronisation · Klang-IDs · Update (Schalter links, „Update“ statt „App-Update“); Klang-IDs mit Stand und „Nochmal versuchen“ jetzt hier
* „Abgleich“ heißt überall „Synchronisation“ (Handy und PC)
+ Handy: Profilbild als Symbol vor „Profil“ in den Optionen (ohne Bild das Standard-Symbol)
* Handy: Albumname in Listen ganz sichtbar, nur die ersten Buchstaben öffnen das Album; Genre-Kacheln mit Cover als Hintergrund
* Handy › Zur Playlist hinzufügen: Umschalter, Suche und „Neu“ in einer Zeile – mehr Playlists sichtbar

## Update 65 · 03.12.2026
+ Handy › Neue Lieder: Filter nach Interpret, „Passt so“ nur für die gezeigten Lieder, keine Interpreten-/Album-Links, rote Zahl am Menüpunkt; „Neu“-Symbol in der Bibliothek (öffnet Neue Lieder)
+ Handy › Optionen: Profil ganz oben; „Update“ (einmal tippen = jetzt prüfen mit Installieren/Nicht installieren, doppelt tippen = Einstellungen und Verlauf); „Meine Geräte“ und „Abgleich & Sync“ darunter
+ Handy › Alben prüfen: Einzel-Titel-Alben, gleiche Namen, ähnliche Schreibweisen, stark überlappende Titellisten – nur Bericht, nichts wird automatisch aufgelöst
+ Handy › Protokoll als Datei herunterladen; bei Fehlern wird es empfohlen
+ Handy › „Zur Playlist hinzufügen“ deutlich größer mit mehr sichtbaren Playlists; letzter Reiter (Playlists/Hörbücher) wird gemerkt
+ PC: Seitenleiste wie bei Spotify (Bibliothek, Playlists, Hörbücher, Neue Lieder, alle Playlists zum Scrollen, ein-/ausklappbar), „+“ → Neue Playlist / Neues Hörbuch / Playlists importieren
+ PC: Suche oben in der Mitte; rechts Glocke, Sync und Profilbild (Name und Bild vom Handy) mit Menü: Handy koppeln, Abgleich, Einstellungen, Vollbild
+ PC: Lieder als Tabelle (Titel, Album, Interpret, Datum, Gehört, Länge, Aktionen) mit sortierbaren Spaltenköpfen, Herz / Sperren / Playlist / Menü in jeder Zeile, Rechtsklick öffnet das Aktionsmenü, Kopfhörer-Symbol für die Wiedergaben
+ PC: Vollbild ohne Titelleiste (F11), Anzeige-Größe in den Optionen, Play ohne laufendes Lied spielt zufällig aus der ganzen Bibliothek; „Wiederentdecken“ und „Neu in der Bibliothek“ im großen Player größer
* Handy: Interpreten mit mehreren Namen („A & B“, „A feat. B“) werden nicht mehr zu eigenen Interpreten – das Lied erscheint bei jedem einzeln; gleiche Alben werden zusammengeführt
* Handy: Kopf klappt in allen Ansichten (Playlists, Hörbücher, Bibliothek, Interpreten, Alben, Genres) stufenlos zusammen; Bibliothek nochmal antippen = Grundansicht und nach oben
* PC: „Abgleich“ nicht mehr in der Seitenleiste, erreichbar über das Profilmenü

## Update 64 · 02.12.2026
+ Synchronisation mit Rückfrage: wer „Sync“ drückt, fragt die andere Seite – ist dort die Automatik aus, kommt „Annehmen / Ablehnen“ (am PC in der Leiste oben, am Handy als Banner); bei „Abgelehnt“ oder keiner Antwort steht kurz „nicht synchronisiert“ und blendet sich wieder aus
+ „Meine Geräte“: Knopf „Sync“ am gekoppelten PC
+ PC: neuer Reiter „Neue Lieder“ (zwischen Hörbücher und Abgleich) – was neu in der Bibliothek ist, mit Sortierung und „Alle gesehen“
+ PC › Import: jede Playlist als breite Karte mit Ziel („Neue Playlist“ / „Ergänzt …“), Zuordnen zu einer bestehenden Playlist direkt in der Liste, Fortschritt rechts
+ PC: Leiste oben zeigt auch „Klang-IDs am Handy: noch x von y“
* Sync meldet „fertig“ erst, wenn beide Seiten wirklich ruhig sind (PC prüft nicht mehr, nichts mehr offen, 12 s stabil) – vorher hörte es zu früh auf, deshalb kam „Synchronisation verfügbar“ gleich wieder und beim nächsten Mal neue Lieder
* Status mit Haken statt Erklärtexten: „Syncthing läuft“ ✓ und „Mit PC/Handy eingerichtet“ ✓; die Verbindung selbst steht darunter nur als Zustand („aktiv“, „ruht“, „wartet auf …“)
* Papierkorb (30 Tage) ist am PC immer an und ohne eigene Zeile
* Handy: Temporäre Syncthing-Dateien zählen nicht mehr als Änderung

## Update 63 · 02.12.2026
! Syncthing verbindet sich wieder zuverlässig: nur noch direkt im eigenen Netz (keine Relais/globale Suche mehr – die lösten am Handy die Fehlerflut aus), Einrichtung schreibt nur noch bei echter Änderung, automatisches Neu-Einrichten höchstens alle 5 Minuten
- Die ständige Meldung „Syncthing mit … verbunden“ ist weg; Protokoll ohne Relais-/DNS-Rauschen

## Update 62 · 02.12.2026
+ Synchronisation zeigt sich auf BEIDEN Geräten: läuft sie (egal wo gestartet), steht am PC in der Leiste oben und am Handy im Banner „Synchronisation läuft“ mit Anzahl – „PC → Handy: noch 12 von 40 Dateien (320 MB) · Handy → PC: noch 3 von 5“; dasselbe in der Benachrichtigung am Handy
+ Nach dem Abgleich meldet es sich auf beiden Seiten: „Synchronisation erfolgreich ✓“ (oder „nicht abgeschlossen“ mit Grund)
* „Synchronisation verfügbar“ ohne den Zusatz, wo sich etwas geändert hat; der Hinweis flackert nicht mehr, wenn das Handy kurz nicht antwortet
* PC: Eine einzige Suche oben (breiter, mit Hinweis je Seite): in Bibliothek und großem Player sucht sie alles (Titel, Interpreten, Alben; dazu Playlists, Hörbücher und Interpreten als Treffer zum Antippen), in Playlists nur Playlists, in Hörbücher nur Hörbücher/Podcasts. Die Suchfelder in den Seiten sind weg
! Handy: Der Kopf über langen Listen – Playlist, Hörbuch und Album – springt beim Runterscrollen nicht mehr, sondern läuft stufenlos mit dem Finger weg (eine gemeinsame Komponente); bei Playlists/Hörbüchern erscheint oben eine schmale Leiste mit Zurück, Name und Abspielen
* Handy: Ziehen zum Aktualisieren lädt jetzt alles neu – Bibliothek, neue Lieder im Sync-Ordner, Playlists vom PC, gemeinsame Daten, Stand von Sync und Eingang – ohne die App neu zu starten

## Update 61 · 02.12.2026
! Sync kam nicht zustande, weil Syncthing nach dem Umschalten pausiert blieb (Handy: „PC nicht verbunden“, obwohl der PC lief): Der Pausen-Zustand wird jetzt nach jedem Start von Syncthing neu gesetzt, nicht nur bei einer Änderung
* „Automatisch synchronisieren“ ist wieder standardmäßig AN (Handy und PC) – wie vorher; wer es abschaltet, bekommt „Synchronisation verfügbar“ + „Jetzt“
* „Jetzt synchronisieren“ wartet bis zu 2 Minuten auf die Verbindung zum PC (PC wartet ebenso) und zeigt den Stand im Banner oben; scheitert es, steht der Grund da und im Verlauf
* Handy: Der Papierkorb-Schritt ist aus Abgleich & Sync entfernt – der 30-Tage-Papierkorb wird immer automatisch eingeschaltet
! Handy: Interpret/Album in der Liederliste lassen sich nur noch über dem Text selbst antippen (rechts bleibt ein Rand frei) – bei langen Namen startet ein Tipp jetzt das Lied statt den Interpreten-/Albumordner zu öffnen
+ Sync-Sperre bei unterschiedlichen App-Versionen: Sind Handy und PC nicht auf derselben Version, ruht die Synchronisation auf beiden Seiten – Syncthing pausiert, „Jetzt synchronisieren“ und „Sync“ sind aus, kein „Synchronisation verfügbar“. Einmal kurz der Hinweis „Version nicht aktuell – Synchronisation nicht möglich“. Verbinden, Musik hören und Steuern gehen weiter; „Trotzdem nutzen“ hebt diese Sperre bewusst nicht auf
! PC: Kompilier-Fixes aus Update 60 (doppelte pause-Funktion, setAuto-Namenskonflikt)

## Update 60 · 02.12.2026
+ Neu: Schalter „Automatisch synchronisieren“ (Handy: Abgleich & Sync, PC: Abgleich, neben Schnell-Sync). Aus (Standard): Syncthing ruht auf beiden Seiten und verbraucht nichts
+ Neu: Ist die Automatik aus und hat sich am PC oder am Handy etwas geändert, erscheint „Synchronisation verfügbar“ – am Handy als Hinweis oben und als wegwischbare Benachrichtigung (auch bei geschlossener App), am PC als Leiste mit „Jetzt synchronisieren“ / „Ausblenden“
+ Neu: „Jetzt synchronisieren“ (Handy-Button und PC-„Sync“) weckt beide Seiten, gleicht ab, wartet bis nichts mehr offen ist, merkt sich den Stand und legt Syncthing wieder schlafen – so weiß die App auch, dass sich auf beiden Seiten nichts geändert hat
+ Neu: Unterschiedliche Versionen – wurde dieselbe Datei auf beiden Seiten geändert, zeigt die App beide mit Datum und Größe; du wählst „Aktuelle“, „Andere nehmen“ oder „Beide“
+ Neu PC: Suchleiste oben im Fenster (auch bei offenem großen Player); sie führt in die Bibliothek und filtert dort bzw. in Playlists und Hörbüchern
+ Neu PC: Prozess-Leiste unter der Titelzeile – Klang-IDs, Musikordner einlesen, Übertragung ans/vom Handy, Eingang – immer sichtbar, solange etwas läuft
+ Neu Handy: Kopplung mit dem PC steht jetzt in Abgleich & Sync
* Klang-IDs zeigen überall nur noch, was in diesem Durchgang offen ist („noch 2000 von 2000“), nicht mehr die ganze Bibliothek – auch in der Benachrichtigung auf dem Sperrbildschirm
* Handy: „Jetzt abgleichen“ heißt „Jetzt synchronisieren“
- Entfernt PC: Statustext „Handy spielt hier / Eigene Musik auf diesem PC“ in der Titelzeile

## Update 59 · 02.12.2026
! Handy: Verbindung zum PC wird jetzt klar getrennt angezeigt – „nicht gekoppelt“, „PC nicht erreichbar“, „PC da, Syncthing nicht verbunden“, „verbunden“. Vorher stand bei funktionierender App-Verbindung fälschlich „PC aus oder App zu“
! Handy: „Verbinden“ tat nichts, wenn noch nicht gekoppelt oder der PC nicht erreichbar war – jetzt führt der Knopf dann zu „Meine Geräte“ (Kopplungscode); „Jetzt verbinden“ gibt es nur, wenn der PC wirklich da ist, und zeigt das Ergebnis
* Handy: Ist der PC über die App erreichbar, Syncthing aber nicht verbunden (z. B. neue IP-Adresse, Syncthing am PC neu gestartet), richtet die App Syncthing nach 20 s von selbst neu ein (danach höchstens alle 90 s); im Verlauf steht, was passiert ist
* Handy: Hinweistext unter „Verbindung“ sagt, was als Nächstes zu tun ist; Neu koppeln hilft nur bei der App-Verbindung, nicht bei Syncthing – das steht jetzt dabei

## Update 58 · 02.12.2026
* Handy: Playlist – die Kopfleiste klappt beim Runterscrollen weich ein und die Sortierzeile blendet sich aus, statt dass die Liste springt
+ Eingang: neuer Name „_Eingang“ (steht in der Ordnerliste ganz oben); der alte Ordner „Eingang“ wird beim Start automatisch umbenannt
+ Klang-ID vor dem Sync: Neue Lieder aus dem Eingang bekommen ihre Klang-ID, bevor sie in die Bibliothek und ans Handy gehen – die ID wandert über den Sync-Ordner (.musikplayer/ids) mit, das Handy muss sie nicht nochmal berechnen. In der Glocke steht der Fortschritt („Eingang: 12 von 40 prüfen · Klang-ID“)
+ Schnell-Sync (Optionen am PC, Optionen › Abgleich & Sync am Handy): neue Lieder gehen ohne vorherige Klang-ID rüber, die IDs werden danach nachgeholt. Schaltet ein Gerät um, fragt das andere groß nach (Einschalten / Nein, so lassen); ist das andere nicht da, wird es später gemeldet
+ Klang-IDs: „N ohne Klang-ID – welche?“ klappt die Lieder auf, bei denen es nicht ging – am PC und am Handy
+ Handy: „Was passiert gerade?“ in der Aktivität zeigt Verbindung, Syncthing, offene MB, Klang-IDs, Eingang am PC, Schnell-Sync und letzten vollständigen Abgleich
+ Handy: Benachrichtigung mit Fortschrittsbalken (auch auf dem Sperrbildschirm), solange übertragen, geprüft oder berechnet wird; eigener Kanal „Sync-Fortschritt“
+ Playlist-Import am PC: „Zuordnen“ ergänzt die CSV in eine vorhandene Playlist, statt den Namen aus der Datei zu übernehmen („Lösen“ nimmt es zurück)
+ Eingang: neue wie vorhandene Lieder zeigen Titel, Interpret, Album, Genre und Cover; Fehlendes steht in Rot als „fehlt“ (PC und Handy)
* Eingang: Entscheidungen laufen im Hintergrund – das Lied verschwindet sofort aus der Liste, man kann gleich weiterklicken. Ein großer Balken zeigt „Wird erledigt … noch N“ und danach „✓ 3 ersetzt · 2 verworfen“; was nicht ging, steht am Lied mit Grund
* Handy: Optionen neu geordnet – App-Update, Abgleich & Sync, Meine Geräte, Profil, Design; die Werkzeuge stehen unter „Musik ordnen“ und „Verwalten“
* Handy: Sortierung (z. B. Meistgehört) bleibt in Bibliothek, Interpreten, Alben, Playlists und Hörbüchern gleich, solange man im Reiter bleibt – auch nach dem Öffnen eines Eintrags und Zurück; neu sortiert wird erst nach einem Reiterwechsel
* Handy: Scrollbalken auch auf den langen Seiten (Optionen, Abgleich & Sync, Meine Geräte, Profil, Update, Sicherung, Download, Ordner, Neue Lieder)
* Handy: „PC nicht erreichbar“ statt „Überträgt …“, wenn der PC aus ist; die Aktivität dreht sich nur noch, wenn wirklich etwas läuft
! Eingang: „Konnte nicht verschoben werden“ nach dem Probehören – die Datei wird jetzt freigegeben und gesperrte Dateien werden mehrmals versucht
! Eingang/Playlists löschen am PC: kein Windows-Fenster („Möchten Sie … löschen?“) mehr – Löschen geht still in den Papierkorb
! Handy: Eine gelöschte Playlist kam als „Playlist vom PC übernommen“ zurück, weil ihre Datei liegen blieb – die Datei wird jetzt mit gelöscht (Syncthing hebt sie 30 Tage im Papierkorb auf)
+ Handy: „Verlauf“ unter Abgleich & Sync (ausklappbar, mit Uhrzeit): PC verbunden/getrennt, Ordner prüft/überträgt, neue Lieder eingelesen – damit man sieht, warum der Abgleich gerade arbeitet
* Eingang: „Anderes Lied mit gleichem Dateinamen“ wird als „Interpret - Titel“ übernommen statt „(2)“; nummeriert wird nur noch, wenn auch der Name schon existiert

## Update 56 · 01.12.2026
* PC-App eigenständig: Bibliothek, Playlists, Hörbücher und Lieblingssongs kommen immer aus dem eigenen Musikordner – egal ob das Handy verbunden, aus oder auf einer anderen Version ist. Der PC spielt immer selbst; kein Umschalten mehr, kein „Übers Handy weiter“
+ Gemeinsame Daten im Sync-Ordner (.musikplayer): Interpret, Album, Genres, gesperrte Lieder, Cover, Umbenennungen und Höranzahl – jedes Gerät schreibt seine eigene Datei, Syncthing verteilt sie. Dasselbe Lied auf beiden geändert: die neuere Änderung gilt; verschiedene Änderungen gelten beide
+ PC: Bearbeiten ohne Handy – Namen übernehmen (Datei wird am PC umbenannt, Playlists und Höranzahl ziehen mit), Interpret, Album, Genres, Sperren/Entsperren, Herz, Cover (Suche direkt am PC: iTunes, Deezer, MusicBrainz)
+ PC Optionen: „Gesperrte Lieder“ mit Entsperren
+ PC ohne Handy: Sleep-Timer, Ausklingen, Songradio und Interpreten-Radio; Vorschläge am Listenende auch nach Genre
* PC Ausgabe: „Handy“ gibt die eigene Warteschlange ans Handy (gleiche Stelle) und steuert es; „Dieser PC“ holt sie zurück. Gibt das Handy auf dem PC aus, spielt der PC die Datei direkt aus dem eigenen Ordner
* PC: Playlists fixieren, Hörbuch/Playlist umstellen und umbenennen direkt in den Playlist-Dateien – das Handy übernimmt es (gleiche Kennung)
* PC: Namensvorschläge und erkannte Genres (✦) kommen vom Handy, solange es verbunden ist; die Genres merkt sich der PC auch danach
* Handy: übernimmt Änderungen vom PC aus den gemeinsamen Daten (auch Cover und Umbenennungen) und erkennt umbenannte, fixierte oder umgestellte Playlist-Dateien
! PC Import: sucht nur noch im eigenen Musikordner (frisch eingelesen) – das Handy wird dafür nicht gebraucht
! PC: Songtexte und Equalizer-Pegel direkt aus der eigenen Datei

## Update 55 · 01.12.2026
+ PC Import: ganzen Ordner mit CSVs wählen; Übersicht sortierbar (Meiste gefunden, Bester Anteil, Name); Playlist öffnen → Filter (Nicht gefunden, Unsicher, Gefunden), ▶ reinhören, „Zuordnen“ mit Suche in der Bibliothek, „Raus“, dann übernehmen
! PC Import: Suche deutlich besser – Groß/Klein, Interpret und Album im Dateinamen egal, Länge zählt stark; vorher wird die Bibliothek frisch vom Handy geholt (neue Lieder wurden nicht gefunden)
! PC holt die Handy-Bibliothek neu, sobald das Handy neue Lieder eingelesen hat
+ Handy: Lautstärketasten steuern den PC auch bei gesperrtem Bildschirm / App im Hintergrund, solange die Musik am PC spielt
+ Mehr Rückmeldung beim Abgleich: PC-Glocke und Handy zeigen jeden Schritt („Musikordner einlesen“, „Prüft den Ordner“, „Neue Lieder einlesen … 400 von 2124“) und danach das Ergebnis mit Uhrzeit; „abgeglichen“ nur, wenn es gerade stimmt (sonst „zuletzt abgeglichen 19:41“)
! PC-Glocke: Zahl wird nicht mehr abgeschnitten
! PC-Steuerung wie am Handy: Zufall mischt wie die App (nicht mehr der eingebaute Zufall), Wiederholen wird auch bei geschlossener App je Liste gemerkt, gestartete Listen übernehmen ihren gemerkten Modus, zweimal schnell Zurück = wirklich ein Lied zurück
! PC ohne Handy: Wiederholen wie am Handy (Liste, Lied, Nur dieses Lied), bei „Lied wiederholen“ spielen Weiter/Zurück dasselbe Lied von vorn, am Listenende ähnliche Musik (Vorschläge mit ⊘ und „+ zur Playlist“)

## Update 54 · 01.12.2026
+ PC: „Import“ links über Sync – Spotify-Playlists per Exportify-CSV übernehmen: mehrere Dateien auf einmal, jedes Lied wird in der Bibliothek gesucht (auch umbenannt: Titel, Interpret, Dateiname, Länge), „x von y gefunden“, Liste mit ✓/?/✗, Name aus dem Dateinamen (änderbar), anlegen oder in gleichnamige Playlist ergänzen
! Handy: Lieder, die per Syncthing vom PC kommen, erscheinen jetzt in der Bibliothek – die App meldet neue/gelöschte Dateien im gemeinsamen Ordner selbst bei Android an (beim Start, nach jeder Übertragung, alle ~2 Minuten während großer Übertragungen und bei „Jetzt abgleichen“)

## Update 53 · 01.12.2026
+ PC Eingang neu: eigene Seite mit Empfehlung und Grund (andere Länge = andere Fassung → beide behalten; sonst Qualität und Angaben), Neu und Vorhanden nebeneinander mit Cover, Qualitätsbalken, Länge, Größe, ✓ Titel/Interpret/Album/Cover
+ PC Eingang: ▶ Probehören beider Versionen, Filter (Neue besser, Vorhandene besser, Gleichwertig, Identisch, Andere Version, Name vergeben), nach Interpret gruppiert, „Empfehlung für alle“ (auch je Interpret) mit Übersicht vorher
+ Eingang auch am Handy prüfen: Optionen › Abgleich & Sync › Eingang am PC – gleiche Empfehlung, Filter, alle auf einmal, Reinhören (PC-App muss offen sein)
+ PC: Glocke oben rechts – dreht sich, solange etwas läuft (Übertragung, Eingang, Klang-IDs), Zahl = offene Entscheidungen; „Prüfen“ und „Jetzt abgleichen“
+ Handy: Zeichen am Reiter „Optionen“ (Zahl bzw. Sync-Symbol), Antippen führt direkt zu „Abgleich & Sync“ mit Aktivität, Fortschritt und „Jetzt abgleichen“ (Handy und PC)
* PC: „Sync“ unten links gleicht immer sofort ab – offene Entscheidungen im Eingang halten nichts auf; Neues ohne Doppel geht direkt ans Handy
* Ersetzen aus dem Eingang: neue Datei landet am Platz der alten (für Handy und Syncthing eine Änderung, keine Löschung) – Playlists und Höranzahl bleiben; bei anderer Endung werden Playlists umgeschrieben (Dateien und am Handy)
* Eingang merkt sich Geprüftes – nach einem Neustart keine neue Klang-ID-Berechnung für dieselben Dateien
! Playlists-Dateien merken sich Hörbuch, Lieblingssongs, fixiert und ihre Kennung – Hörbücher landen nicht mehr bei den Playlists (PC ohne Handy, Neuinstallation)
! Papierkorb (Syncthing) zeigt nur noch wirklich Gelöschtes – ältere Fassungen geänderter Playlists nicht mehr
! Unterschiedliche App-Versionen sperren auch den Abgleich nicht mehr, solange die Verbindung gleich ist
! PC: Kompilier-Fix (ScrollPage) übernommen

## Update 52 · 30.11.2026
+ Handy: Gleich beim ersten Start die Frage nach dem echten Equalizer (nicht erst, wenn man im Player draufdrückt)
! Handy und PC: Playlists springen beim Abspielen nicht mehr nach oben („Meistgehört“) – neu sortiert wird erst beim nächsten Öffnen des Reiters
+ PC: „Spielt aus <Playlist>“ im großen Player (anklicken öffnet sie), Songradio und Interpreten-Radio werden angezeigt
+ PC: laufende Playlist mit Equalizer auf dem Bild, Name orange, ▶ wird Pause – auch wenn sie am Handy gestartet wurde
+ PC: Equalizer-Symbol beim laufenden Lied (Liste, Playlist, Mini-Player) – bewegt sich echt zur Musik
+ PC: Namensvorschläge im großen Player immer sichtbar, sobald das Handy verbunden ist (Speichern wie am Handy)
* PC: Scrollbalken überall gut sichtbar und greifbar (auch Optionen, Abgleich, Dialoge)

## Update 51 · 30.11.2026
+ PC wie am Handy: links Bibliothek · Playlists · Hörbücher · Abgleich, unten Sync · Optionen
+ PC Bibliothek: Umschalter Bibliothek · Interpreten · Alben · Genres (wie am Handy), Kacheln mit Bildern, Sortier-Menü mit Richtung (wird gemerkt)
+ PC Playlists und Hörbücher: Kacheln oder Liste mit Bild, 📌 fixiert, Suche, „+ Neue Playlist“, ⋮ mit Fixieren, Umbenennen, Umwandeln, Löschen; geöffnete Playlist mit großem Kopf
+ PC „Zu Playlist hinzufügen“ wie am Handy: Playlists ⇄ Hörbücher, Bilder, „schon drin“, Häkchen raus = entfernen, „+ Neu“
+ Höranzahl gemeinsam: was der PC ohne Handy spielt, wird beim nächsten Verbinden aufs Handy dazugerechnet; der PC zeigt die Zahlen vom Handy
* PC Liederzeile: größeres Cover, Interpret anklickbar, Höranzahl
! PC: Umlaute aus Tags („BÃ¶hse“ → „Böhse“), Cover aus MP3-Dateien ohne Handy
- PC: Hinweise wie „kommt über Syncthing auf den PC“ entfernt

## Update 50 · 30.11.2026
+ PC: Ordner „Eingang“ im Musikordner – neue Musik dort ablegen; die App prüft jedes Lied per Klang-ID, Neues kommt nach „Interpret\Album“ und geht erst dann ans Handy (Syncthing lässt den Eingang aus)
+ PC: Gibt es ein Lied schon, entscheidest du: neue behalten (alte ersetzen), beide behalten oder neue verwerfen – mit Qualität (kbit/s, Größe) und ★ für die bessere
+ PC: „Sync“ unten links – Musikordner neu einlesen, Eingang sofort prüfen, Handy-Bibliothek neu holen; Zahl am Symbol, wenn etwas auf dich wartet
+ PC ohne Handy: ohne Verbindung (oder wenn die Versionen nicht zusammenpassen) spielt der PC seine eigene Musik – Bibliothek, Interpreten, Playlists-Dateien, großer Player, Songtext, Cover aus der Datei
+ PC: Ist das Handy plötzlich weg (App zu, kein Netz, deinstalliert), übernimmt der PC Warteschlange und Stelle – spielte die Musik am PC, läuft sie ohne Pause weiter
+ PC: Spielt der PC seine eigene Musik, bleibt er dabei, auch wenn das Handy wieder auftaucht – oben „Übers Handy weiter“ wechselt zurück
* Unterschiedliche App-Versionen sperren nicht mehr – nur noch, wenn sich die Verbindung Handy↔PC wirklich geändert hat (dann Hinweis oben statt Sperrseite)
* PC: Optionen ganz unten links, Abgleich mit eigenem Symbol

## Update 49 · 30.11.2026
+ PC: Bearbeiten – Schalter „Bearbeiten“ (Bibliothek, großer Player, Optionen), Standard aus; geht nur, wenn das Handy verbunden ist
+ PC: im ⋮ an jedem Lied Namensvorschlag übernehmen, Umbenennen, Interpret, Album, Genres (mehrere), Cover suchen, Herz, Sperren
+ PC: im großen Player Titel, Interpret, Album, Genre und Cover anklicken zum Ändern; Namensvorschlag schwebt über der Equalizer-Welle
+ PC: Aktionsmenü ⋮ wie am Handy – an jedem Lied und im großen Player: Als Nächstes, Warteschlange, Playlist, Favorit, Songradio, Zum Interpreten, Bearbeiten ›, Datei im Ordner zeigen, Sperren
+ PC großer Player: Sleep-Timer und Ausklingen (laufen am Handy, gelten auch wenn der PC spielt)
+ PC: Interpret anklicken öffnet den Interpretenordner (Lieder nach Album, Abspielen, Zufall, Interpreten-Radio); Zurück führt wieder in den Player
+ PC: Titel anklicken zeigt das Lied in der Bibliothek; „Ähnlich wie <Playlist>“ öffnet die Playlist
+ PC Bibliothek: Umschalter Titel / Interpreten
! Sleep-Timer und Ausklingen laufen weiter bzw. halten an, wenn die Ausgabe auf dem PC liegt
* PC großer Player wie am Handy: Genre-Zeile „✦ Pop · Soundtrack“ anklicken = Genres, Cover-Knopf oben rechts am Cover, Interpret unterstrichen
* PC Genres-Dialog wie am Handy (alle Genres als Chips, Neues Genre, „Automatisch“, ⓘ); Bearbeiten-Schalter nur als Stift
* Ausgeführt wird alles am Handy (gleiche Logik); geänderte Dateien kommen per Syncthing bzw. Abgleich auf den PC, die Liste lädt danach neu
! PC Syncthing: Haken „verbunden“ erst bei echter Verbindung; Handy: Papierkorb-Zeile mit „Einschalten“

## Update 48 · 30.11.2026
+ Syncthing in die App eingebaut (Handy) bzw. mitgeliefert (PC, falls keins installiert) – keine Syncthing-Fork-App, kein Browser mehr
+ Einrichten mit einem Klick: „Mit Handy verbinden“ (PC) bzw. „Verbinden“ (Handy) – Ordner, Geräte und Papierkorb (30 Tage) auf beiden Seiten
+ Handy: Fortschritt (% und GB offen), „Nur im WLAN“, „Nur beim Laden“, „Pausieren“, Protokoll
+ PC: Fortschritt zum Handy, Pausieren, frühere Geräte (z. B. alte Syncthing-App) aus dem Ordner nehmen
* Syncthing: kostenlos (Open Source, MPL-2.0), syncthing.net

## Update 47 · 30.11.2026
+ Optionen › „Abgleich & Sync“ (Handy) bzw. Abgleich-Seite (PC): wählen zwischen Abgleich (selbst starten) und Syncthing (Ordner bleibt von selbst gleich)
+ Syncthing: gemeinsamer Ordner, Einrichten in Schritten mit Haken; am PC prüft die App Syncthing selbst und schaltet den Papierkorb (30 Tage) mit einem Klick ein
+ Syncthing-Papierkorb am PC ansehen und Lieder zurückholen
+ Playlists als Dateien im Ordner „Playlists“ (.m3u8) – am PC geänderte werden am Handy übernommen
* Mit Syncthing: kein „Abgleichen“-Knopf, „Zu Playlist“ am PC ohne Handy/PC-Auswahl
* Klang-IDs und „Unterwegs (Tailscale)“ jetzt unter „Abgleich & Sync“
* Syncthing-Ordner „.stversions“ und Konfliktkopien tauchen nicht als Lieder auf

## Update 46 · 30.11.2026
+ Genres neu suchen: Fortschritt mit Balken (x/y Lieder), danach „Fertig · …“ bzw. „Pausiert …“ – in den Optionen und im Genres-Reiter
* Genres: erst pro Lied (MusicBrainz), Interpreten-Genre (iTunes) nur noch, wo gar nichts gefunden wurde – dadurch deutlich schneller
+ Songradio im Liedmenü (Handy und PC): dieses Lied, dann ähnliche – Interpreten-Radio im Interpreten-Menü
+ PC: „Zu Playlist“ im Liedmenü und im großen Player – Handy-Playlists, auf Wunsch zusätzlich als Playlist-Datei im PC-Musikordner (.m3u8)
+ Ordnung (Abgleich am PC): ★ zeigt die empfohlene Seite, „★ Empfehlung“ übernimmt sie für alle

## Update 45 · 30.11.2026
+ Abgleich am PC, neuer Reiter „Ordnung“: Lieder, die auf beiden Geräten liegen, aber anders abgelegt oder benannt sind – je Interpret mit Übersicht (Alben/ohne Album), aufklappbar bis zum einzelnen Lied
+ Wahl je Interpret oder Lied: ◀ so wie am Handy / so wie am PC ▶ – übernommen werden Ordner, Dateiname, Titel, Interpret und Album (bei MP3 auch in der Datei); nichts gewählt = bleibt
* Keine doppelten Lieder: es wird nur verschoben/umbenannt, nie kopiert; belegte Namen bleiben („Name schon vergeben“)

## Update 44 · 30.11.2026
! Interpreten: gleiche Namen in anderer Schreibweise („2Pac“/„2PAC“) sind jetzt ein Interpret – die Liste zeigte sonst nur die Lieder der selteneren Schreibweise

## Update 43 · 30.11.2026
* Großer Player: Cover größer – Namensvorschlag schwebt jetzt über dem Equalizer (Speichern → weg, nichts verschiebt sich), weniger Abstand zur Songtext-Karte
* Songtext auf dem Cover nutzt die ganze Fläche
+ Songtext zu schnell/zu langsam? „‹ früher · später ›“ stellt in halben Sekunden nach, wird je Lied gemerkt (auch für den PC)
* Songtext: bei mehreren Fassungen wird die mit der passendsten Länge genommen
+ Genres: das laufende Lied wird sofort nachgeschlagen; Optionen › „Genres neu suchen“
* Genres aus der Datei (z. B. „DE Rock“) bleiben und werden um Online-Genres ergänzt

## Update 42 · 30.11.2026
! Cover-Suche: Karaoke, Tribute, „im Stil von“ & Co. fliegen raus; Sammelalben („Classics“, „Hits“) nach hinten, Treffer vom Interpreten nach vorn
! PC aus: Ausgabe geht von selbst zurück aufs Handy (nach spätestens ~15 s, beim Beenden der PC-App sofort)

## Update 41 · 30.11.2026
+ Songtext im großen Player (Handy und PC): gesungene Zeile leuchtet, Antippen springt dorthin
+ Zwei Arten, in den Optionen mit Vorschau wählbar: Cover antippen (Text statt Cover), Karte unter dem Player (nach unten scrollen, ⤢ für ganzen Text) – oder beides
+ Songtext-Quellen: .lrc-Datei neben dem Lied, Text in der Datei (MP3) oder online von LRCLIB; wird gespeichert

## Update 40 · 30.11.2026
+ Genres: mehrere je Lied (z. B. Rock, Folk, Pop) – pro Lied aus MusicBrainz, zusätzlich zum Datei-Tag, höchstens 3
* Genres: „Hip Hop“ und „Hip-Hop“ (und ähnliche Schreibweisen) sind ein Genre
! Zeitleiste stand nach dem Angleichen auf 0:00 (Handy-Player stand still, während der PC spielte)
* Lautstärke vorhören nur, wenn das Handy spielt (am PC hört man die Vorschau nicht)

## Update 39 · 30.11.2026
+ Vorschläge: Player zeigt „✨ Ähnlich wie <Playlist>“ – dorthin legt „+“ das Lied (Handy groß/klein, PC)
+ PC: Equalizer zeigt echte Musik, auch wenn das Handy spielt (Lied wird still ausgewertet, ~1–3 s)

## Update 38 · 30.11.2026
! Namensvorschläge: Nummer hinter dem Interpreten fällt weg („2Pac - 01 - Soldier Like Me“ → „Soldier Like Me“, „(22) …“)
! Namensvorschläge: „ - “ in Klammern trennt nicht mehr („Rob The Robbers (Featuring I - 20 And Young Buck)“ bleibt ganz)
! Namensvorschläge: nie mehr ein Strich am Anfang des Namens
* Ganz klein geschriebene Titel bekommen große Wortanfänge („rob the robbers“ → „Rob The Robbers“)
+ ⚠ Prüfen: ungewöhnliche Vorschläge sind rot markiert und gehen bei „Alle übernehmen“ nicht mit
! Großer Player: nach „Dateinamen übernehmen“ verschwand das Genre (und ggf. das Cover) bis zum Liedwechsel
! Genres: Lieder lassen sich wieder markieren (gedrückt halten), Kopf wie bei Interpret/Album
! Wiederholen an: Vorschläge, die schon angehängt waren, laufen nicht mehr mit – die Liste beginnt wirklich von vorn
* Liste wiederholen + Zufall: jede Runde neu gemischt, nie dasselbe Lied direkt hintereinander
+ Vorschläge (nach dem Ende einer Liste): statt Zufall ⊘ „Gefällt mir nicht“ (kommt nach dieser Liste seltener), statt Wiederholen „+ zur Playlist“, aus der du kommst – Handy und PC
* Vorschläge bleiben eine Überraschung: in der Warteschlange nur „Danach: ähnliche Musik“
* Nach Hörbüchern keine Vorschläge
* Sperren-Knopf im großen und kleinen Player ist jetzt das Schloss wie überall
* Scrollbalken in allen langen Listen und Kacheln (Genres, Suche, Warteschlange, Neue Lieder, Ordner, Aufräumen, Papierkorb, Jam, Optionen …), auch am PC
! „Name gibt es schon – wird nummeriert“ stimmte nicht mehr → „Name schon vergeben“

## Update 37 · 30.11.2026
* Equalizer stößt nicht mehr oben an: automatische Aussteuerung, logarithmisch wie das Ohr (Handy und PC)
! Cover-Suche: nach Ändern des Suchbegriffs blieben die alten Bilder stehen
* Cover-Suche: Treffer erscheinen, sobald die erste Quelle antwortet; schon gesuchte Begriffe sofort; dünner Balken statt Kreisel
+ Cover-Suche: „Suchen“ auf der Tastatur sucht sofort
! Genres: Zurück aus einem Genre behält die Position in der Übersicht
! Genres: nochmal auf „Bibliothek“ tippen schließt das Genre bzw. scrollt nach oben (wie Interpreten/Alben)

## Update 36 · 29.11.2026
+ Optionen › Stille prüfen: alle Lieder mit übersprungener Stille, Balken vorher/nachher, sortierbar, Karten oder Liste
+ Anhören: Anfang und Ende, jeweils vorher und nachher
+ ✂ Zuschneiden: Datei wirklich kürzen (verlustfrei, MP3; Tags und Cover bleiben, Original in den Papierkorb)
+ ✓ So lassen · ⊘ Nie kürzen – mit Rückgängig

## Update 35 · 29.11.2026
+ Album aufheben: Lieder zurück in den Ordner des Interpreten, kein Album mehr (mit Rückgängig)
* Abgleich übersichtlich in Reitern: Aufs Handy · Auf den PC · Vielleicht · Bessere Angaben
+ Abgleich: Filter, „Alle“/„Keine“, Häkchen je Lied, Länge, Zähler „gewählt von“
+ Abgleich: Auge = nicht mehr vorschlagen (bleibt für spätere Abgleiche), „wieder zeigen“
+ PC: im Abgleich reinhören (▶), auch das Gegenstück zum Vergleichen

## Update 34 · 29.11.2026
! PC: „Lied wiederholen“ – Weiter und Zurück spielen dasselbe Lied von vorn (auch am Handy bei Zurück)
+ PC: Wiederholen-Knopf mit „Nur dieses Lied“ wie am Handy
! Gesperrte Lieder: Interpret aus der Suche zeigte „6 Lieder“, beim Öffnen aber keine – jetzt mit Schloss sichtbar
+ „Entsperren“ im Menü von Lied, Interpret, Album, Genre (statt nochmal „Sperren“)
+ Playlist / Hörbuch: „Inhalt sperren“ – Lieder raus aus Mediathek, Jam und Abgleich, die Playlist spielt sie weiter
! Rückgängig nach dem Sperren hebt die Sperre ganz auf – auch nach dem Wischen zur Vollsperre
! Großer Player: Menü bei gesperrten Liedern wieder bedienbar
! Abgleich: aus der Mediathek gesperrte Lieder gingen trotzdem auf den PC

## Update 33 · 29.11.2026
+ Versionsprüfung Handy ↔ PC: bei unterschiedlichen Versionen sperrt der PC Wiedergabe und Abgleich
+ Wer älter ist, bekommt „aktualisieren“ angeboten (am PC direkt, am Handy unter Meine Geräte)
+ „Trotzdem nutzen“ mit Warnung – gilt nur für genau diese beiden Versionen
+ Klang-IDs immer sichtbar (Handy: Optionen › Meine Geräte, PC: Abgleich): „x von y ✓“, Balken, „ohne Klang-ID“ mit „Nochmal versuchen“
+ PC: mehrere Musikordner (auch auf anderen Laufwerken); ★ = Ziel für neue Lieder vom Handy
* PC: Ordnerauswahl im Windows-Aussehen, mehrere auf einmal, Pfad einfügen möglich
! PC: gewählter Musikordner erschien erst nach erneutem Öffnen
! Equalizer folgt wieder der Musik (Analyse wird bei Liedwechsel bzw. ausbleibenden Daten neu angehängt)

## Update 32 · 29.11.2026
+ Klang-Erkennung: jedes Lied bekommt eine Klang-ID (Ton-Schlüssel + Klang-Fingerabdruck), offline auf Handy und PC
+ Abgleich PC ↔ Handy prüft in 4 Stufen: gleiche Datei · früherer Name · gleicher Klang · Name und Länge
+ „Vielleicht schon da“: Unsicheres wird nicht kopiert, du entscheidest (nicht angehakt)
+ „Bessere Angaben“: hat eine Seite saubereren Interpret/Titel/Album, wird Übernehmen vorgeschlagen (★)
+ Das Handy merkt sich frühere Dateinamen beim Umbenennen
+ Jam: Übernehmen erkennt Lieder, die du schon hast, auch wenn der andere sie ganz anders benannt hat
* Abgleich vom PC aus nutzt dieselbe Prüfung (rechnet auf dem Handy)

## Update 31 · 29.11.2026
+ Equalizer-Welle als Hintergrund im Mini-Player
+ Genres-Reiter mit Suchfeld, Buchstaben, Sortierung und Listen-/Kachelansicht wie die anderen Reiter
* Umschalter Bibliothek · Interpreten · Alben · Genres zeigt alle Namen (Symbol über dem Namen)
! Beim Wechsel auf Genres rutschte alles nach oben (Suchfeld fehlte)

## Update 30 · 29.11.2026
+ Danach ähnliche Musik: am Ende einer Liste geht es mit passenden Liedern weiter (✦ in der Warteschlange)
+ Sprachsteuerung: Mikrofon im Suchfeld („Spiel Interstellar“), „Spiele … mit Musikplayer“ über Google, Suche in Android Auto
+ Versionsverlauf unter Optionen › App-Update (neu, verbessert, behoben, entfernt)
+ PC: Designs wie am Handy (hell, dunkel, Farben), eigene Auswahl
+ PC: Empfehlungen unter dem großen Player (runterscrollen)
* PC: großer Player klappt aus der unteren Leiste auf, nur noch eine Lautstärke, weniger Text
* Equalizer wächst als fließende Welle direkt aus dem Fortschrittsbalken (Handy und PC); am PC mit echtem Pegel
* App-Update zeigt die Build-Nummer; abgebrochene Installation wird erkannt
! „Update bereit: 1.8“, obwohl 1.8 installiert war (gleichzeitige Builds bekamen dieselbe Version)
! PC: Cover blieb beim Liedwechsel am alten Lied hängen
* Umbenennen: „Name schon vergeben“ statt „Titel (1)“
- PC: Reiter „Läuft“ (der Player klappt jetzt aus der Leiste auf)

## Update 29 · 29.11.2026
+ Genres: automatisch aus den Dateien bzw. nach Interpret erkannt (✦ = vorläufig)
+ Genres bearbeiten (Lied, Album, Interpret, Mehrfachauswahl), eigene Genres anlegen
+ Bibliothek › Genres mit farbigen Kacheln; Genres in der Suche
+ Genre klein im großen Player (Handy und PC)

## Update 28 · 29.11.2026
* Ein Aktionsmenü für überall: Symbolreihe oben, Gruppen „Bearbeiten ›“ und „Dieses Lied ›“
* Interpret-, Album- und Playlist-Menü im gleichen Aufbau

## Update 27 · 29.11.2026
+ Eine Lautstärke für Handy und PC: Regler am PC, Handy-Tasten regeln den PC, wenn er spielt

## Update 26 · 29.11.2026
+ PC: großer Player mit Schallplatte, Warteschlange und Herz
+ PC: Abgleich mit dem Musikordner (beide Richtungen, ohne Löschen)
* PC: gleiches App-Symbol wie am Handy

## Update 25 · 29.11.2026
+ Jam: Lieder, Alben, Interpreten und Ordner nicht teilen (für andere unsichtbar)
+ Jam: Übernehmen nur mit Nachfrage beim Besitzer
! Build-Fehler nach überschriebener Store-Datei

## Update 24 · 29.11.2026
* Lückenlos abspielen (früher „Stille überspringen“) viel vorsichtiger, Ausnahme je Lied
* Sanft ausklingen (früher „Ausfaden“) wie der Sleep-Timer
* Weniger Erklärtext, Erklärungen hinter ⓘ
- Mindestlänge für Stille

## Update 23 · 29.11.2026
+ Unterwegs mit Tailscale: PC und Handy über das Internet verbinden (optional)

## Update 22 · 29.11.2026
+ Musikplayer für Windows: Musik vom Handy am PC, QR-Kopplung, Ausgabe PC oder Handy

## Update 21 · 29.11.2026
+ Meine Geräte: Handy für gekoppelte PCs erreichbar, Steuerung und Stream

## Fix App-Update · 28.11.2026
! „Installation abgebrochen“ auf Xiaomi: Update läuft jetzt über den Android-Installer

## Update 20 · 28.11.2026
+ Reiter Jam statt Suche (Suche steckt im Suchfeld der Bibliothek)
* Versionsnummern 1.1, 1.2, 1.3 …

## Update 19 · 28.11.2026
+ Wiederholen „Nur dieses Lied“
* Markieren statt Springen in Liedzeilen, Auswahl bleibt bis zum Bestätigen
* Cover-Suche mit mehr Ergebnissen und Seiten
* Zu Playlist: Playlists mit dem Lied stehen oben
! Cover verschwand nach gleichzeitigem Umbenennen

## Update 18 · 28.11.2026
+ Musik herunterladen (geprüfte Seiten, Torrent-App), neue Downloads werden gefunden

## Update 17 · 28.11.2026
* Kompakter Sortier-Knopf ⇅

## Update 16 · 28.11.2026
+ Design: hell, dunkel, Farben; Profilbild drehen
* Feste Werkzeugleiste in allen Reitern, Herz-Filter, Kachel-Bibliothek

## Update 15 · 28.11.2026
+ Automatische Sicherung, Wiederherstellen nach Neuinstallation
* Papierkorb übersteht eine Neuinstallation

## Update 14 · 28.11.2026
+ App-Update direkt aus der App
* Sortierung wird gemerkt
! Build-Fehler in der Warteschlange

## Update 13 · 28.11.2026
+ Alben-Reiter, eine Suche für alles
* Gleicher Aufbau in allen Reitern, Standard „Meistgehört“

## Update 12 · 28.11.2026
* Jam: Unterbrechungen, erneutes Beitreten, Bearbeiten im Jam gesperrt
+ Neue Warteschlange mit „Wer hat es eingereiht“

## Update 11 · 28.11.2026
+ Lautstärke angleichen (−14 LUFS), bei MP3 verlustfrei

## Update 10 · 28.11.2026
+ Papierkorb mit 30 Tagen Wiederherstellen

## Update 09 · 28.11.2026
+ Jam: gemeinsam hören mit gemeinsamer Ausgabe

## Update 08 · 28.11.2026
+ Jam: Bibliotheken im WLAN teilen
