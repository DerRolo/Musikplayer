# Haushaltsbuch und Krypto-Buch

Zwei Apps in einer: ein **Haushaltsbuch** für Einnahmen, Ausgaben, Konten und Auto, und ein **Krypto-Buch** für Coins, Wallets, Börsen und die Steuer darauf. Beide laufen als **Android-App** (APK) und als **Web-App im Browser** (PC, Mac, iPhone, jedes Handy). Beide arbeiten mit denselben Daten, wenn du sie synchronisierst.

Es gibt kein Konto, keinen Server und keine Werbung. Deine Daten liegen in einem **privaten GitHub-Repository**, das dir gehört.

## Das Wichtigste in Kürze

- **Eine App, zwei Bereiche:** Oben rechts wechselst du mit einem Tipp zwischen Haushaltsbuch und Krypto-Buch.
- **Überall nutzbar:** Android-App, PC-Browser, iPhone-Browser. Die Web-Version lässt sich zum Home-Bildschirm hinzufügen und verhält sich dann wie eine App.
- **Synchron auf allen Geräten:** Handy und PC sehen dieselben Daten. Ein Kopplungscode verbindet ein neues Gerät in Sekunden.
- **Deine Daten bleiben bei dir:** Es gibt keinen fremden Server. Der Zugang wird auf dem Gerät gespeichert.
- **Rückgängig statt Angst:** Fast jede Aktion hat ein „Rückgängig". Gelöschtes kommt mit einem Tipp zurück.
- **Deutsch und Englisch**, umschaltbar in den Einstellungen.
- **Datensicherung** als Datei jederzeit möglich (Einstellungen).

---

## Haushaltsbuch

Für den Alltag: schnell buchen, übersichtlich auswerten, nichts doppelt pflegen.

### Buchen (Tab „Eintragen")
- Eine Buchung hat **Datum, Betrag, Von, Nach, Info** und **genau eine Kategorie**. Dazu optional **Zusätze** (mehrere Schlagworte), eine **Steuer-Rubrik** und einen **Beleg-Hinweis**.
- Die Kategorie wählst du in zwei Schritten: erst **Ausgabe, Einnahme oder Intern**, dann nur die passenden Kategorien dazu. Das ist auf dem Handy viel übersichtlicher.
- Die App **merkt sich** zu jedem Empfänger die letzte Kategorie, den Zusatz und die Steuer-Rubrik. Meist tippst du nur Betrag und Empfänger.
- Auch das zuletzt benutzte Konto und das zuletzt gewählte Datum bleiben stehen.
- Ein schwebender **„Buchen"-Knopf** unten rechts erscheint, solange der eigentliche Knopf außerhalb des Bildschirms ist.
- Selten gebrauchte Felder sind in Ausklappbereichen („Zusatz, Steuer, Beleg" und „Auto / Scheckheft"). Die App merkt sich, ob du sie offen gelassen hast.
- **⛽ Tanken** legt den Tankvorgang und die Buchung in einem Schritt an. **🔁 Serie nachtragen** bucht vergessene Zahlungen von … bis … auf einmal.
- **Am PC:** Enter springt zum nächsten Feld, Strg+Enter bucht sofort.

### Konten
- Girokonto, Bargeld, PayPal, Depot: Der Stand ist die Summe aller Buchungen.
- **Kontostand abgleichen:** Du gibst den echten Stand ein, die Differenz wird als „Ausgleich" gebucht. Ausgleich zählt weder als Einnahme noch als Ausgabe.
- Konten lassen sich in **Gruppen** zusammenfassen, **umbenennen** (alle alten Buchungen ziehen mit), **archivieren** oder löschen.

### Regelmäßige Zahlungen
- Miete, Abos, Versicherungen, Gehalt: einmal anlegen, die App bucht jede fällige Zahlung **beim Öffnen automatisch**.
- Wahlweise mit „manuell bestätigen", dann erscheint sie als Hinweis und du bestätigst oder überspringst sie.
- Oben siehst du, wie viel Fixkosten und feste Einnahmen pro Monat anfallen.

### Buchungen und Auswertung
- **Buchungen:** durchsuchen, filtern, bearbeiten, löschen.
- **Auswertung:** Einnahmen, Ausgaben und Übrig pro Monat, Jahr oder gesamt. „Wofür das Geld ging" nach Kategorien und die Entwicklung über die Zeit.
- **Export:** Auswertung als PDF, alle Buchungen als CSV, Jahresübersicht als PDF.

### Steuer (Haushaltsbuch)
- Alles, was du beim Buchen für die Steuererklärung markierst, landet automatisch in der passenden Rubrik, mit **Summe pro Jahr**.
- Buchungen mit Zusätzen wie Bildung, Spenden oder Versicherungen schlägt die App als Kandidaten vor.
- **Fahrten** (zum Beispiel zur Uni) mit Kilometern und einstellbarer Pauschale pro km. Tankkosten zählen nicht doppelt.
- **PDF** als Übersicht für das Finanzamt.

### Auto
- Mehrere **Fahrzeuge** (Auto, Motorrad), alte lassen sich archivieren.
- **Tankbuch** mit Verbrauch und Kosten pro 100 km, als druckbare Tabelle (PDF).
- **Scheckheft:** Inspektion, HU/TÜV, Reparatur, Reifen mit Datum und Kilometerstand. Die App merkt sich, wann etwas wieder fällig wird.
- **Fahrtenbuch** und **Kostenübersicht** (gesamt, pro Jahr, pro Monat).

---

## Krypto-Buch

Ein vollständiges Buch für deine Coins, gebaut für die deutsche Steuer, aber auch einfach als Übersicht nutzbar.

### Design
In den Einstellungen beider Apps wählst du **Hell, Dunkel oder System** und ein **Farbschema**: Standard, Ozean, Wald, Sonnenuntergang, Lavendel, Rosé, Graphit, Sepia oder AMOLED-Schwarz. Jedes Schema gibt es in hell und dunkel. Die Wahl gilt für beide Apps zusammen.

### Verbinden
Beim ersten Start fragt jede App nach dem Daten-Repository: entweder per **Kopplungscode** von einem schon verbundenen Gerät oder **von Hand** mit GitHub-Name, Repository-Name und Zugangs-Token (leere Felder, Vorgaben als graue Platzhalter). Das Krypto-Buch kann zusätzlich den **Zugang des Haushaltsbuchs** übernehmen. Es legt dafür ein eigenes Repository `krypto-daten` an, damit sich die Apps nicht überschreiben.

**Getrennte Repositories:** Haushaltsbuch und Krypto-Buch brauchen **jeweils ein eigenes** Repository. Die Apps verweigern das Verbinden mit einem Repository, das Daten der anderen App enthält (geprüft am Namen, am Inhalt und vor jedem Synchronisieren), und schreiben dort nichts. So können Haushaltsdaten nie versehentlich überschrieben werden.

### „Was ist neu“ in den Einstellungen (ab 4.22)
- Unter „Version … Details und Updates“ steht jetzt eine kurze Änderungsliste (Neu / Besser / Behoben), die letzten drei Versionen offen, ältere unter „Ältere Versionen“. Sie ist in der App eingebaut und funktioniert offline, in APK, Web-App und Browser gleich.
- Quelle ist `changelog.json`. `python3 gen_changelog.py` erzeugt daraus `www/changelog.js` (Anzeige) und `CHANGELOG.md`. Bei jedem Update zuerst dort die Zeilen eintragen, dann das Skript laufen lassen.

### Schwebender Knopf auch bei Schnell, kürzere Texte (ab 4.21)
- Der schwebende Knopf unten rechts (er erscheint, sobald der Speichern-Knopf außerhalb des Bildschirms liegt) gibt es jetzt auch bei „⚡ Schnell“ (Haushaltsbuch und Krypto-Buch). Er heißt dort **Merken**. Im Krypto-Buch gibt es ihn auch im Formular „Eintragen“ („Speichern“).
- Der Schnell-Knopf heißt kurz „Merken“ statt „Zwischenspeichern“, der Erklärtext ist auf eine Zeile gekürzt. Die Reiter im Krypto-Buch heißen „Eintragen · Schnell · Regel · Import“, damit sie in einer Zeile bleiben.

### Weniger Hinweise, Regelbuchungen in „Zuletzt“ (ab 4.20)
- **Auffällige Buchungen** erscheinen nicht mehr in der Glocke und zählen nicht mehr im roten Zähler. Sie stehen nur noch im manuellen Prüfen (Menü). Außerdem sind sie viel strenger: nur Buchungen der letzten 45 Tage, bei Empfängern mit mindestens 8 Buchungen, mehr als das Sechsfache des üblichen Betrags und mindestens 150 € darüber. Betrag 0, negativ oder weit in der Zukunft bleiben im Prüfen. Die Glocke meldet nur noch mögliche Doppelbuchungen, ähnliche Namen und wartende Schnell-Einträge.
- **Regelmäßige Buchungen** erscheinen jetzt in „Zuletzt“ (Sortierung „zuletzt eingetragen“), sobald sie gebucht wurden. Schon gebuchte ältere Regelbuchungen werden nach ihrem Datum einsortiert.

### Schnell-Einträge im Krypto-Buch, eigene Datei je Eintrag (ab 4.19)
- **Krypto-Buch:** Buchen → „⚡ Schnell“. Art (Kauf, Verkauf, Tausch, Transfer, Reward), Wallet antippen (aktive Wallets, zuletzt genutzte zuerst), Coin (Vorschläge aus den letzten 120 Tagen), Menge, „Zwischenspeichern“. Gebucht wird nichts. In der Liste zeigt „fehlt noch“, was zum Buchen fehlt. „Buchen“ öffnet das normale Formular, nach dem Speichern verschwindet der Eintrag. Die Glocke meldet neue wartende Einträge.
- **Speicherung:** In beiden Apps ist jeder Schnell-Eintrag eine eigene Datei (`hschnell/<id>` im Haushalts-Repo, `kschnell/<id>` im Krypto-Repo). So überschreiben sich Handy und PC nicht mehr. Entfernte Einträge werden als Grabstein `{i,del:1}` markiert. Schnell-Einträge aus 4.18 (in der Konfiguration) werden beim ersten Start automatisch umgezogen.
- Ohne Verbindung zum Repo liegen die Krypto-Einträge lokal (`kb-quick`).

### Haushaltsbuch: Schnell-Einträge, Glocke, bessere Vorschläge (ab 4.18)
- **Schnell-Einträge:** Eintragen → „⚡ Schnell“. Betrag eintippen, ein Konto antippen, einen vorgeschlagenen Empfänger antippen (oder tippen), „Zwischenspeichern“. Es wird nichts gebucht. Unten steht die Liste „Zwischengespeichert“. „Buchen“ übernimmt einen Eintrag ins normale Formular (alles vorausgefüllt, du ergänzt, was fehlt). Nach dem Buchen verschwindet er aus der Liste. Das ✕ entfernt einen Eintrag (mit „Rückgängig“). Die Liste wird mit deinen Einstellungen synchronisiert und gesichert.
- **Glocke:** Wie im Krypto-Buch. Rote Zahl für Neues. Die Liste zeigt wartende Schnell-Einträge, mögliche Doppelbuchungen, ähnlich geschriebene Namen und auffällige Buchungen, jeweils mit Knöpfen zum Korrigieren („Zweite löschen“, „Alle zu …“, „Bearbeiten“, „Passt so“).
- **Vorschläge nach Gewohnheit:** Bei Von und Nach stehen die Konten und Empfänger oben, die du in den letzten 120 Tagen am häufigsten benutzt hast. Hast du eine Seite gewählt, kommen die dazu passenden Gegenstücke zuerst. Schon der Klick ins leere Feld zeigt die Liste.
- **Eingeklappte Bereiche:** Unter „Zusatz, Steuer, Beleg“ und „Auto / Scheckheft“ stehen die gewählten Werte als kleine Chips, auch wenn der Bereich zu ist.

### Kursansicht, Börsen-API-Zugang, zuletzt benutzte App (ab 4.17)
- **Kursansicht:** In der Übersicht bei den Beständen auf den unterstrichenen **Kurs** (oder „Kurs fehlt“) tippen. Von unten öffnet sich ein Diagramm mit 1T, 1W, 1M, 1J und Max (Quelle Binance, notfalls CoinGecko). Mit dem Finger über das Diagramm fahren zeigt den Kurs zu jedem Zeitpunkt. „Kurs von Hand ändern“ setzt den Kurs in der App.
- **API-Zugang:** Wallets → Börse bearbeiten → „Anbindung per API“ → „Binance per API abrufen“. Außerdem im aufgeklappten Börsen-Wallet der Knopf „Per API abrufen“. Das Ziel-Wallet ist dann schon vorausgewählt.
- **Zuletzt benutzte App:** Haushaltsbuch und Krypto-Buch merken sich, wo du zuletzt warst, und öffnen beim Start wieder diese App. Der Wechselknopf setzt das neu.

### Wallet-Zeile (ab 4.16)
Adressen zeigen statt des Netzwerknamens das Coin-Symbol (Name als Tooltip). Bei mehr als drei Adressen klappt „+N weitere Adressen“ die ganze Liste aus. Das Synchronisieren ist nur noch ein Symbol (⟳, ✓ wenn synchron) direkt neben „Abfragen erlauben“.

### Binance per API (ab 4.15)
Buchen → Importieren → **Binance (API)**. Die App ruft Binance direkt vom Gerät ab, ohne Server dazwischen.
- **Schlüssel:** In Binance unter Konto → API-Verwaltung einen Schlüssel mit **nur Leserechten** anlegen. Schlüssel und Secret liegen nur auf dem Gerät (`localStorage` `kb-bn`), nie im GitHub-Repository und nicht im Backup. „Schlüssel löschen“ entfernt sie.
- **Was geholt wird (einzeln abwählbar):** Ein-/Auszahlungen (Krypto mit Hash, Euro, Karten-/Bankkäufe), Spot-Trades, Convert, Kleinstbeträge (→ BNB), Rewards/Airdrops und Simple Earn. Zusätzlich die Bestände (Spot, Funding, Earn).
- **Vorschau statt Automatik:** Alles landet in der üblichen Import-Vorschau. Gebucht wird erst nach „Importieren“. Schon vorhandene Buchungen (auch aus der CSV) werden erkannt.
- **Gebühren:** Auszahlungen: Betrag minus Gebühr wird übertragen, die Gebühr getrennt beim Sender gebucht. Kartenkäufe: Gebühr getrennt vom Kaufpreis.
- **Abgleich:** Nach dem Import werden die Binance-Bestände mit dem Wallet verglichen. Abweichungen erscheinen bei den Auffälligkeiten.
- **Trades:** Binance liefert Trades nur je Handelspaar. Die App prüft Paare zu allen Coins, die sie bei Bestand, Ein-/Auszahlungen, Convert und Rewards findet. „Weitere Coins“ und „Gründlich“ erweitern die Suche für Coins, die komplett verkauft wurden.
- **EUR-Werte:** Aus Binance-Kursen zum Zeitpunkt (geschätzt). Mit „EUR-Werte später holen“ geht der Abruf schneller, die Werte fehlen dann zunächst.
- **Grenzen:** Nicht getestet gegen das echte Konto (Entwicklung ohne Netzzugang). Pro Abruf werden mehrere hundert Anfragen gestellt. Delistete Paare werden evtl. nicht gefunden. Nicht-EUR-Fiat wird übersprungen.

### Version und Updates
- Oben rechts steht die Version (zum Beispiel `v4.9`). Unten in den Einstellungen zeigt „Version … Details und Updates“ App-Version, Build-Nummer der APK, Plattform und Repository.
- **Nach Update suchen** (nur sinnvoll in der Android-App) liest die neueste **Release** im öffentlichen GitHub-Repository. Gibt es eine neuere APK, erscheint „Update verfügbar“ mit **Installieren**. Die App lädt die Datei selbst herunter (mit Prozentanzeige) und startet die Installation. Du bestätigst nur noch einmal im Android-Dialog. Beim ersten Mal fragt Android, ob die App „Apps installieren“ darf. Ohne den eingebauten Installer (ältere APK) öffnet der Knopf stattdessen den Browser-Download. Optional sucht die App beim Start von selbst (höchstens alle 12 Stunden).
- **Sicherheits-Scans:** Android und der Hersteller (z. B. Xiaomi-Sicherheit, Google Play Protect) prüfen jede Installation selbst. Das kann die App nicht abschalten. In den Einstellungen dieser Systemdienste lässt sich die Prüfung für Apps aus anderen Quellen abschwächen oder ausschalten. Die Menünamen unterscheiden sich je nach Geräteversion.
- Updates lassen sich nur über die alte App installieren, wenn der **Signaturschlüssel gleich** bleibt. Dafür sorgt das Secret `KEYSTORE_B64`. Es darf nie geändert oder gelöscht werden.
- Die Web-Version aktualisiert sich beim Neuladen selbst.

### Benachrichtigungen (Glocke)
- Oben rechts zeigt die **Glocke** mit roter Zahl, was neu ist: neue **Auffälligkeiten** nach dem Synchronisieren und Coins, die **ab jetzt steuerfrei** sind (Haltefrist von einem Jahr erreicht). Antippen öffnet die Liste, die Zahl verschwindet. Ein Eintrag führt direkt zur Buchung oder Ansicht. Die Liste gilt pro Gerät und prüft beim Öffnen der App.
- **Einstellungen** sind in beiden Apps das **Zahnrad**. Der Wechsel zwischen Haushalt und Krypto sitzt direkt links davon.

### Haushaltsbuch: Buchen-Knopf
Der Buchen-Knopf ist grau, bis Datum, Betrag, Von, Nach und Kategorie ausgefüllt sind. Tippen zeigt, was noch fehlt. Der schwebende Knopf blendet sich aus, sobald der feste Knopf sichtbar ist oder du darunter bist.

### Kurse
- In der Übersicht lädt **„⟳ Kurse“** neben dem Gesamtwert die aktuellen Kurse (schnell). **„⟳ Verlauf“** neben 1W/1M/6M/1J/Max holt den Kursverlauf für die Grafik (dauert länger).
- Das **„i“** mit der Erklärung steht überall ganz rechts.

### Wallets und Börsen
- Beim Anlegen wählst du **Börse** (Binance, KuCoin …) oder **Wallet** (Ledger, MetaMask, Atomic Wallet …). Jedes hat seinen eigenen Bestand.
- Ein Wallet kann **mehrere öffentliche Adressen** in verschiedenen Netzwerken haben. Das Netzwerk wählst du aus einer Liste mit Logos.
- Ein Wallet kann einem anderen Menschen gehören („Verwahrt bei"), zum Beispiel Familie. Anteile lassen sich ausweisen („Mit anderen geteilt").
- **Vergleich bei ähnlichen Buchungen:** Fund aus der Blockchain und deine vorhandene Buchung stehen untereinander mit Pfeil, Menge, Datum und Hash. „Ja, dieselbe Transaktion“ verbindet beide und übernimmt Hash, Gegenadresse und Gebühr.
- **Netzwerk automatisch erkennen:** In der Netzwerk-Auswahl einer 0x-Adresse prüft **„🔍 Netzwerk automatisch erkennen“** alle EVM-Chains (Ethereum, BNB Chain, Polygon, Arbitrum, Optimism, Base, Avalanche) auf Guthaben und Transaktionen. Aktive Netzwerke lassen sich einzeln wählen oder alle zusammen übernehmen. Ein Netzwerkname im Feld passt nur, wenn die Adresse dazu passt.
- **Netzwerk:** Bei einer eingetragenen Adresse zeigt die Auswahl nur passende Netzwerke. BEP2-Adressen (`bnb1…`) werden erkannt, die Chain ist aber eingestellt; bitte die 0x-Adresse (BNB Chain, BEP20) nutzen.
- **Löschen oder zusammenführen:** Im Wallet-Editor gibt es **Zusammenführen** (Buchungen wandern in ein anderes Wallet) und **Wallet löschen** (mit Rückfrage und Rückgängig; Buchungen des Wallets werden mitgelöscht).
- **Status:** aktiv, archiviert, tot, gehackt, infiltriert. Tote und gehackte Wallets zählen nicht zum Portfolio, ihre Buchungen bleiben für die Steuer erhalten.

### Buchungen
- Kauf, Verkauf, Tausch, Transfer, Gebühr, Reward/Staking, Bestand, Verlust, Euro-Ein- und -Auszahlung.
- Ein Kauf kann auf Wunsch gleich die **Euro-Einzahlung** davor mitbuchen. Das Feld **Transaktions-Hash oder Link** ist überall verfügbar.
- **Regelmäßig:** Sparpläne und Staking-Rewards, die sich wiederholen.
- **Import per CSV:** Binance (Spot-Trade-History) und Atomic Wallet. Bereits vorhandene Buchungen werden erkannt und übersprungen.

### Übersicht
- Gesamtwert, investiertes Geld, Gewinn und Verlust, Verlauf als Grafik, Anteile pro Coin.
- Pro Coin: Menge, Kurs, Durchschnitts-Einkaufskurs und jede einzelne Anschaffung mit **„noch X Tage bis steuerfrei"**.
- Coins lassen sich **ausblenden**, als **verloren abschreiben** oder als **NFT / Sonstiges** markieren (zählt dann nicht in den Gesamtwert, bleibt aber für die Steuer erhalten).
- Kurse kommen aus der öffentlichen Binance-Abfrage, bei Bedarf auch von CoinGecko. Du kannst Kurse jederzeit von Hand überschreiben.

### Wallets abgleichen und Ordnung halten
- **Abgleichen** und **Auf 0 setzen** pro Coin und für das ganze Wallet, auch für das Euro-Guthaben.
- **Lücken und Korrekturen:** Eine eigene Ansicht zeigt, wo Bestand fehlt, und listet alle von der App oder dir eingetragenen Korrekturen mit Coin, Menge und Wallet. Einzelne oder ganze Gruppen lassen sich löschen.
- Die App schlägt **passende Buchungen** vor (zum Beispiel eine Abschreibung hier und eine fehlende Menge dort) und macht daraus auf Wunsch einen echten Transfer.
- **Stichtag** pro Wallet: Alles davor gilt als gesetzt und wird nicht mehr gemeldet.
- Mehrere Geräte gleichzeitig? Die Synchronisation führt Änderungen zusammen und verhindert doppelte oder wieder auftauchende Buchungen.

### Synchronisieren mit der Blockchain (auf Knopfdruck)
- Pro Wallet erlaubst du mit einer **Checkbox „Abfragen erlauben"**, dass der Stand abgefragt wird. Es wird nie dauerhaft im Hintergrund abgefragt.
- Mit **„⟳ Synchronisieren"** holt die App den aktuellen Bestand deiner Adressen und zeigt Abweichungen zu deinen Buchungen.
- Für Bitcoin und die Ethereum-Netzwerke (Ethereum, BNB Chain, Polygon, Arbitrum, Optimism, Base, Avalanche) schlägt sie dazu **Buchungen vor**: Transfers zwischen deinen Wallets werden als Transfer erkannt, Gebühren hängen an der Buchung. **Gebucht wird nur, was du bestätigst.**
- Wallets, denen du vertraust, können eindeutige Fälle **gleich automatisch eintragen**. Unklares (zum Beispiel ein Ausgang an eine fremde Adresse) bleibt immer offen.
- **Hash-Abgleich:** Stimmt der Transaktions-Hash mit einer deiner Buchungen überein, schlägt die App nichts doppelt vor, sondern fragt, ob es dieselbe Transaktion ist.
- **Auffälligkeiten:** Alles, was beim Synchronisieren auffällt, steht nicht in der Wallet-Liste, sondern in einer eigenen Ansicht über **⋯ → Auffälligkeiten**, nach Wallet sortiert: Buchungsvorschläge, Abweichungen („Bestand weicht ab"), Lücken und passende Buchungen. In der Wallet-Zeile bleibt nur eine Kurzinfo mit Link. Offene Vorschläge bleiben pro Gerät gespeichert.
- **Ähnliche Buchungen:** Bevor die App einen Transfer vorschlägt, sucht sie vorhandene Buchungen mit gleichem Coin, fast gleicher Menge (±2 %) und Datum (±10 Tage), zum Beispiel einen Verlust oder Bestand auf der Gegenseite. Du wählst: **„Ist dieselbe Transaktion"** (verbinden) oder **„Durch Transfer ersetzen"**. Beim Buchen eines Transfers warnt die App zusätzlich, wenn es beim Ziel-Wallet schon etwas Ähnliches gibt. So entsteht kein doppelter Abgang.
- **Spam:** Unerwünschte Token lassen sich markieren und werden danach überall ignoriert.
- Netzwerke mit Bestandsabfrage: Bitcoin, Ethereum, BNB Chain, Solana, Cardano, Tron, Polygon, Arbitrum, Optimism, Base, Avalanche, XRP, Celestia, Zilliqa, VeChain, Litecoin, Stellar, Cosmos, MultiversX (EGLD, früher Elrond).
- Bei jeder Abfrage sehen die öffentlichen Dienste die Adresse und deine IP-Adresse. Seed-Phrasen und Private Keys gehören nirgends in die App.

### Steuer (Krypto)
- Berechnung nach **FIFO oder LIFO**, wahlweise **je Wallet** oder **gemeinsamer Topf**.
- **Haltefrist von einem Jahr:** Veräußerungen danach sind steuerfrei, davor steuerpflichtig. Die Freigrenze ist hinterlegt (bis 2023: 600 €, ab 2024: 1.000 €).
- **Steuerbericht als PDF** mit großer Übersicht oben (steuerpflichtig, steuerfrei, Rewards), allen Veräußerungen, Rewards und Gebühren sowie einer **Anlage mit allen Korrekturbuchungen**.
- **CSV-Export** der Daten für Excel oder Steuersoftware.
- Export und Berechnungseinstellungen stehen im Steuer-Tab nebeneinander.
- **Wichtig:** Die App ersetzt keine Steuerberatung. Prüfe Ergebnisse und offene Lücken, bevor du etwas einreichst.

---

## Installation

### Android
1. Im Repository unter **Releases** die neueste Datei `Haushaltsbuch_v1.N.apk` laden.
2. Auf dem Handy öffnen, „Installation aus unbekannten Quellen" erlauben.
3. Beim ersten Start mit GitHub verbinden (Kopplungscode oder Zugang von Hand).

Updates: Neue APK laden und drüberinstallieren. Das klappt nur, wenn alle APKs mit demselben Schlüssel signiert sind (Secret `KEYSTORE_B64`, siehe unten). Ändert sich der Schlüssel, meldet Android einen Konflikt und die App muss einmal neu installiert werden.

### Web (PC, Mac, iPhone)
- Die Web-Version läuft über **GitHub Pages**. Link im Browser öffnen, optional „Zum Home-Bildschirm hinzufügen".
- Sie funktioniert auch auf Geräten, auf denen du keine APK installieren kannst (zum Beispiel iPhone).
- Nach einem Update einmal neu laden (Strg+F5 am PC). Die Versionsnummer steht ganz unten in den Einstellungen.

### Synchronisation einrichten
1. Zwei **private** GitHub-Repositories für die Daten anlegen: eines fürs Haushaltsbuch, eines fürs Krypto-Buch.
2. In der App einen Zugangstoken eintragen, oder auf einem schon verbundenen Gerät einen **Kopplungscode** erzeugen und ihn auf dem neuen Gerät einfügen.
3. Ab dann sind alle Geräte synchron. Oben rechts zeigt ein Punkt den Zustand („synchron", „lokal gespeichert").

---

## Technik

- Reine Web-Technik (HTML, CSS, JavaScript), kein Framework, jede App eine einzige Datei: `index.html` (Haushaltsbuch) und `krypto.html` (Krypto-Buch).
- Android-App: dieselbe Web-App in einer **Capacitor**-Hülle, gebaut von **GitHub Actions** (`apk.yml`). Jeder Lauf erzeugt eine nummerierte APK als Release.
- Web-Version: **GitHub Pages** (`web.yml`), läuft nach dem Android-Bau.
- Synchronisation: `gh.js` (Haushaltsbuch) und `ghk.js` (Krypto-Buch) speichern in deine privaten Repositories und führen Änderungen von mehreren Geräten zusammen.
- Offline-Fähigkeit über einen Service Worker (`sw.js`).
- PDF-Erzeugung mit jsPDF (im Ordner `vendor`).
- Netzzugriffe der Apps: GitHub (Sync), Binance und CoinGecko (Kurse), Icon-CDN (Coin-Logos, werden zwischengespeichert) und die Blockchain-Dienste, nur auf Knopfdruck.

### Schlüssel für Updates
Damit die APK sich über die alte installieren lässt, nutzt der Android-Bau immer denselben Signaturschlüssel. Er liegt als Secret `KEYSTORE_B64` in den Repository-Einstellungen (Settings → Secrets and variables → Actions). Die Fingerabdruck-Prüfsumme steht in den Release-Hinweisen. Sichere den Schlüssel, geht er verloren, muss die App neu installiert werden.

## Für Entwickler und KI-Helfer

Die verbindlichen Arbeitsregeln stehen in [`AI_RULES.md`](AI_RULES.md). Kurzfassung: Änderungen gelten app-weit für vergleichbare Stellen, beide Apps sehen und bedienen sich gleich, Daten und Einstellungen werden nie unbeabsichtigt überschrieben, und der Prüfstatus wird ehrlich gemeldet.
