## 0.1.11

### Online-Meetings
- **Meeting-Links landen im Termin:** Links zu Zoom, Microsoft Teams, Google Meet, Jitsi, Webex, GoTo Meeting, Whereby,
  BigBlueButton und anderen Diensten stehen jetzt im Ort-Feld des Termins und oben in den Notizen, zusammen mit
  Meeting-ID und Kenncode. Steht derselbe Link zweimal in einer Einladung, übernimmt NotiToCal ihn nur einmal.
- **Einladung als eigene Nachricht:** Kommt die Einladung kurz nach der Ankündigung eines Termins als eigene Nachricht
  im selben Chat, ergänzt NotiToCal den eben erkannten Termin, statt einen zweiten anzulegen. Das klappt auch, wenn der
  Link zuerst kommt und Tag und Uhrzeit erst danach. Passen mehrere Termine, wird nichts automatisch zugeordnet, die
  Einladung erscheint dann als Vorschlag.
- **Das Thema wird zum Titel:** Nennt eine Einladung ein Thema, heißt der Termin so.
- Ist „Nachrichtentext behalten“ aus, steht der Link nur im Ort-Feld.
- Das Ergänzen per eigener Einladung klappt auch bei Nachrichten, die über die Telegram-Kontoverbindung kommen.
- Zoom-Einladungen mit deutscher Zeitangabe wie „Zeit: 01.Jan..2026 06:30 PM“ werden mit dem richtigen Tag und der
  richtigen Uhrzeit erkannt.

### Erkennung: Datum, Titel und Notizen
- **„Heute“ und „morgen“ bei der Uhrzeit zählen:** Nennt eine Nachricht einen relativen Tag direkt bei der Uhrzeit und
  zusätzlich ein anderes Datum, das nur eine Frist ist, wird der Termin auf den relativen Tag gelegt.
- **Fristen verschieben keinen Termin mehr:** Anmeldeschluss, Fristen oder „bis zum …“ neben einem Termin zählen nicht
  als dessen Tag. Die Frist steht stattdessen in den Notizen, zum Beispiel „Anmeldeschluss: 01.01.2026“. Nennt eine
  Nachricht nur eine Frist, wird wie bisher eine Aufgabe mit diesem Fälligkeitsdatum daraus.
- **Aufgeräumte Titel:** Wörter wie „heute“ oder „morgen“, Nebensätze in Klammern, offene Klammern und Links fallen aus
  dem Titel weg.
- **Worum es geht, steht oben in den Notizen:** Schreibt jemand, worum es geht, oder nennt ein Thema, steht das als
  erste Zeile der Notizen.
- Im Stil „Fokus“ fehlt die Zeile „Fokuszeit“ bei Meetings und Calls, dort passt sie nicht.

### KI-Assistenten im Heimnetz (neu)
- **KI-Zugriff:** Unter Einstellungen › KI-Zugriff kannst du KI-Assistenten erlauben, NotiToCal in deinem Heimnetz zu
  finden und zu nutzen. Der Zugriff ist standardmäßig aus und funktioniert nur im eigenen WLAN oder LAN.
- **Zugänge mit eigenen Rechten:** Für jeden Assistenten erstellst du einen eigenen Zugang und wählst, was er darf:
  anonymisiert lesen und Einträge vorschlagen, nur Einstellungen anpassen, nur lesen oder alles. Einen Zugang kannst du
  jederzeit widerrufen.
- **Anonymisiert:** Namen, Links, E-Mail-Adressen und Telefonnummern sieht der Assistent nur als Platzhalter. Schickt er
  sie zurück, setzt NotiToCal auf deinem Gerät wieder die echten Angaben ein. Beim Zugang „Nur lesen“ kannst du das
  abschalten.
- **Nichts geht ohne dich nach außen:** Möchte ein Assistent etwas ändern, wodurch Daten woandershin gingen, etwa ein
  Ziel oder einen Dienst, wartet die Änderung auf deine Freigabe.

### Modell auf dem Gerät
- Ein fertig heruntergeladenes Modell wird automatisch ausgewählt, auch wenn die Modellseite vorher geschlossen wurde.
- Klarere Hinweise im Eintrag, wenn kein Modell genutzt werden kann: ob keines ausgewählt ist oder die Modelldatei fehlt,
  und dass es sich unter „Modelle“ beheben lässt.

## 0.1.10

### Datenschutz und Berechtigungen
- **Klare Erklärung vor dem Benachrichtigungszugriff:** Bevor NotiToCal Android nach dem Zugriff fragt, zeigt die App,
  welche Daten gelesen werden, wofür, wo sie verarbeitet und wie lange sie gespeichert werden. Erst nach „Zustimmen“
  öffnen sich die Android-Einstellungen.
- **Standort standardmäßig nur ungefähr:** Für den Wohnort und die Adresssuche reicht jetzt der ungefähre Standort.
- **Standortverlauf mit eigener Erklärung:** Den genauen Standort fragt die App nur noch für den optionalen
  Standortverlauf ab, nach einer Erklärung, was gespeichert wird. Ungenaue Positionen landen nicht mehr im Verlauf.
- **Play-Store-Version:** Dort merkt sich der Standortverlauf Orte nur, solange die App geöffnet ist, ergänzt durch den
  Import der Google-Maps-Zeitachse. Die Versionen von GitHub fragen wie bisher auch im Hintergrund ab.

## 0.1.9

### Neue Sprachen
- **Japanisch, Chinesisch (vereinfacht), Russisch und Türkisch:** Die App-Oberfläche gibt es jetzt in diesen vier
  Sprachen, insgesamt also in 11 Sprachen. NotiToCal erkennt Termine auch in Nachrichten in diesen Sprachen, zum Beispiel
  „明日15時に渋谷で打ち合わせ“, „Встреча в пятницу в 15:00 в офисе“ oder „Yarın saat 14:00'te toplantı var“.
- Alle Beispiele in der Stil-Auswahl gibt es in jeder App-Sprache.

### Stile
- **Drei neue Stile:** „Gruppenchat“ (💬, Ort oben, darunter wer was geschrieben hat), „Übersicht“ (Uhrzeit, Ort und
  Notizen untereinander) und für Aufgaben „Mit Fälligkeit“ (⏰ mit Fälligkeitsdatum).
- Leere Angaben hinterlassen keine leeren Zeilen wie „📍“ oder „Ort:“ mehr. Notizzeilen wie „Mitbringen:“ bleiben in
  jedem Stil erhalten.
- Ändert sich Zeit oder Ort eines Eintrags nachträglich, zeigt der Stil die neuen Angaben.
- Lange Titel werden in der Vorschau sauber gekürzt, im Kalender bleiben sie vollständig.

### Gespräche und Gruppenchats
- **Nachträge werden übernommen:** Schreibt jemand kurz danach „doch lieber 20 Uhr“ oder „im Café Lotte“, ändert
  NotiToCal den eben erkannten Termin, statt einen zweiten anzulegen.
- **Absagen im Chat:** „Sorry, wir müssen absagen“ verwirft den noch offenen Vorschlag. Einträge, die schon im Kalender
  stehen, bleiben unangetastet.
- Ein im Gespräch genannter Tag („Samstag geht bei mir“) wird übernommen, auch wenn die Uhrzeit erst später kommt.
- Der Titel nennt das Thema des Gesprächs („Weihnachtsmarkt mit Kai und Nina“) statt eines Treffpunkts.

### Erkennung
- Erkannt werden jetzt auch Kurzformen wie „Kino am Fr um 20:15“, Verschiebungen („auf Sonntag 19 Uhr verschieben“),
  Tippfehler wie „morgn“ und Anlässe wie „zum Essen“, „Kaffee“, „Retro“ oder „Kneipenquiz“.
- **Paketnachrichten:** Ein angekündigtes Zustellfenster („kommt morgen zwischen 10 und 13 Uhr“) wird wie bisher ein
  Termin. „Wurde zugestellt“ wird kein Termin mehr. KI-Modelle folgen jetzt derselben Regel.

### Ortserkennung
- Abkürzungen wie „Str.“, „Bhf.“ oder „Hbf.“ und unvollständige Adressen werden erkannt und für die Suche ausgeschrieben.
- Räume („Raum 2.14“, „room Atlas“), Treffpunkte ohne Doppelpunkt und ein Lokal vor der Adresse („Café Lotte,
  Hauptstr. 3“) werden als Ort übernommen.
- „Bei mir“, „im Büro“ oder „bei Oma“ werden nur über Orte ergänzt, die NotiToCal schon kennt, und nie im Internet
  gesucht. Online-Treffen bekommen keinen erfundenen Ort mehr.

### Erkennung: Titel und Notizen
- **Titel sagen, was, mit wem und wo:** Statt eines ganzen, abgeschnittenen Chatsatzes („Ich gehe davon aus, dass …“)
  heißt ein Termin jetzt zum Beispiel „Essen mit Tom im Restaurant“, „Kaffee mit Jonas im Café Mondschein“ oder
  „Lunch with Sam at Rosie's“. Ein Satzstück, das schon wie ein Titel aussieht („Probe im Gemeindesaal“), bleibt.
  Absender ohne Person (Praxis, Lieferdienst) stehen weiter in Klammern.
- **Namen ohne Emoji und nur mit Vornamen** im Titel („Kino mit Anna und Lukas“). Mit „Absender im Titel“ aus
  verschwinden auch diese Namen.
- **Notizen passen zum Termin:** Über der Nachricht steht, von wem und über welche App sie kam. Ist die Uhrzeit nur
  geschätzt („heute Abend“ → 19:00), steht das dabei. Ein aus mehreren Chat-Nachrichten zusammengesetzter Termin
  bekommt die Nachrichten zum Plan (mit Absender) als Notizen, nicht mehr nur die letzte Nachricht des Chats.
- **Weniger falsche Termine:** Ein Wochentag in der Vergangenheit („sie war Montag schon hier“) wird nicht mehr zum
  nächsten Montag. Ein Termin, den erst noch jemand ansetzt („er stellt einen Termin ein“, „I'll send you an invite“),
  wird ohne Uhrzeit kein Kalendereintrag.
- **Geschätzte Uhrzeiten werden nie automatisch eingetragen:** Höchstens 80 % Sicherheit, NotiToCal fragt vorher.
- Ein aus dem Chat zusammengesetzter Termin erklärt jetzt richtig, warum er nicht automatisch eingetragen wurde
  (vorher stand dort widersprüchlich „Automatisch eingetragen …“).
- Die Duplikatprüfung vergleicht Titel ohne Absendernamen; kurze Titel desselben Absenders gelten dadurch nicht mehr
  vorschnell als verwandt.

### Sicherung und Gerätewechsel
- **Du wählst selbst, was in die Sicherung kommt:** Zugangsdaten, Standortverlauf, Nachrichtenverlauf,
  Duplikat-Verlauf, Widget-Einstellungen, Screenshots und On-Device-Modelle lassen sich einzeln an- und abwählen.
  Einstellungen, Quellen, Ziele und Regeln sind immer dabei.
- **Auch beim Einspielen wählst du aus:** Die App zeigt, was die Sicherung enthält, und du übernimmst nur die Teile,
  die du willst – zum Beispiel nur den Nachrichtenverlauf auf ein schon eingerichtetes Gerät. Abgewählte Teile bleiben
  auf dem Gerät, wie sie sind. Nach dem Passwort fragt die App nur, wenn ein gewählter Teil es braucht.
- Die Sicherung kann jetzt auch den **Nachrichtenverlauf** mitnehmen. Daraus entstehen die **Statistik** und die
  **Startseite**: Nach einem Gerätewechsel sind beide wieder da, statt leer zu beginnen. Der Verlauf enthält
  Nachrichtentexte und Absender und wird deshalb – wie der Standortverlauf – nur mit deinem Sicherungspasswort
  verschlüsselt gespeichert.
- **Screenshots und Vorschaubilder** der Einträge können mitgesichert werden, ebenfalls nur verschlüsselt.
- **Heruntergeladene On-Device-Modelle** können mitgesichert werden, damit sie auf dem neuen Gerät nicht erneut
  heruntergeladen werden müssen. Ein ausgewähltes Modell ist nach dem Einspielen wieder eingestellt.
- **Widget-Einstellungen** (Aussehen, Kalender, Schaltflächen) werden gesichert. Auf dem neuen Gerät bekommt ein neu
  platziertes Widget derselben Art automatisch diese Einstellungen.
- Mit Bildern oder Modellen wird die Sicherung eine ZIP-Datei; ohne sie bleibt es eine JSON-Datei wie bisher.
- Beim Erstellen und Einspielen einer Sicherung zeigt die App einen Fortschrittshinweis.
- Wird dieselbe Sicherung zweimal eingespielt, entstehen keine doppelten Einträge; vorhandene Einträge auf dem neuen
  Gerät bleiben erhalten. Wiederhergestellte Nachrichten werden nicht noch einmal in den Kalender eingetragen, falls
  sie erneut eintreffen.
- Enthält eine Sicherung keinen Nachrichtenverlauf (alle Sicherungen aus NotiToCal 0.1.8 und älter sowie aus
  CalNotifAI), sagt die App das nach dem Import ausdrücklich. Statistik und Startseite beginnen dann leer.
- Ältere Sicherungen lassen sich weiterhin wie bisher einspielen.

## 0.1.8

**Neustart mit Version 0.1.8.** Ältere Versionen wurden aus Kompatibilitätsgründen entfernt. Bitte diese Version neu
installieren, falls sich die alte nicht aktualisieren lässt.

NotiToCal macht aus Benachrichtigungen, Screenshots, Sprachnachrichten und geteiltem Text automatisch Termine und
Aufgaben. Diese Version gibt es als zwei Android-Pakete: `arm64-v8a` für praktisch alle Handys seit 2019 und
`armeabi-v7a` für ältere 32-Bit-Geräte. Voraussetzung ist Android 12 oder neuer.

### Neu in dieser Version
- Sicherungen aus der Vorgänger-App **CalNotifAI** (alle bekannten Sicherungsformate) und aus älteren NotiToCal-Versionen
  lassen sich wiederherstellen. Sie werden beim Import automatisch auf den aktuellen Stand gebracht.
- Ist eine Datei keine lesbare NotiToCal- oder CalNotifAI-Sicherung, sagt die App das klar und ändert nichts.
- Bessere Terminerkennung, auch wenn ein Termin über mehrere Chat-Nachrichten verteilt ist.

### Woher NotiToCal Termine liest
- **Benachrichtigungen** frei wählbarer Apps, z. B. WhatsApp (auch Business), Signal, Telegram, Threema, SMS und RCS,
  Gmail, Outlook, Teams, Slack und Discord. Gruppen-Chats lassen sich ausschließen.
- **WhatsApp, SMS/RCS und Telegram** mit eigenen Filtern („alle außer …“ oder „nur …“ für Gruppen, Kontakte und
  Absender), Schutz vor Nachrichtenfluten und dem Aussortieren von Einmal- und Sicherheitscodes.
- **E-Mail über IMAP** (nur lesend, mehrere Konten, wählbares Zeitfenster).
- **Telegram** über einen eigenen Bot oder die Telegram-User-API mit einer Telethon-Bridge (Anleitung in der App,
  läuft auch in Termux auf dem Handy).
- **Screenshots** aus gewählten Ordnern, auf Wunsch nur von bestimmten Apps. Texterkennung auf dem Gerät (ML Kit),
  per Vision-KI oder kombiniert. Auch Bilder in Benachrichtigungen können ausgewertet werden.
- **Sprachnachrichten** über die Transkripte der App Anti-Vocale, die NotiToCal automatisch aus deren Export-Ordner holt.
- **Kalendereinladungen (.ics)** aus einem überwachten Ordner oder über das Teilen-Menü.
- **Teilen-Menü und Zwischenablage:** beliebigen Text oder ein Bild an NotiToCal schicken.
- **Widgets:** „Foto-Termin“ (Foto aufnehmen und auswerten) und eine Übersicht der Sprachmemos, anpassbar.

### Wie NotiToCal erkennt
- **Intelligente Regeln** offline in 7 Sprachen. Sie verstehen z. B. „übermorgen“, „nächsten Freitag“, „halb 4“,
  Zeitspannen, Dauern, Fristen, Verschiebungen und Feiertage.
- **KI auf dem Gerät:** Modelle wie Qwen, Gemma, Phi oder DeepSeek herunterladen oder eine eigene `.task`-Datei
  importieren. Nachrichten verlassen dabei das Handy nicht.
- **KI-Dienste:** OpenAI, Anthropic Claude, Google Gemini, xAI Grok, Mistral, Groq, OpenRouter, DeepSeek oder jeder
  OpenAI-kompatible Dienst. Schlüssel liegen verschlüsselt im Android Keystore.
- **KI im eigenen Netz:** Ollama, LM Studio, oMLX, llama.cpp, LocalAI oder vLLM.
- **Eigener Server** (PHP mit MySQL/MariaDB), der den KI-Schlüssel hält und einen Kalender-Feed bereitstellt.
- Ein **Vorfilter** schickt nur Nachrichten an die KI, die nach Termin oder Aufgabe aussehen. Fällt die KI aus,
  übernehmen die Regeln.
- **Ersetzungsliste:** Namen und Begriffe werden vor jeder KI-Anfrage ersetzt und danach wieder eingesetzt.
- **Strenge** in drei Stufen oder fein einstellbar: je Typ automatisch, fragen oder aus, Mindest-Sicherheit,
  Ruhezeiten, Sperrwörter und gesperrte Absender.

### Wohin die Einträge gehen
- **Handy-Kalender** (Google, Samsung, Exchange, DAVx⁵ und andere) ohne eigenes Login, Kalender-Apps, Tasks.org und
  OpenTasks, Google Tasks und Samsung Reminder.
- **Todoist, CalDAV** (z. B. Nextcloud, iCloud, mailbox.org), **Notion**, der eigene Server mit Kalender-Abo,
  **Webhook** (z. B. n8n, Home Assistant, Make, Zapier), **Tasker, MacroDroid und Automate** sowie Teilen an jede App.
- **KI-Routine:** Ein KI-Anbieter deiner Wahl bekommt den Eintrag samt Nachricht und führt deine Anweisung aus, etwa eine
  Agenda vorbereiten oder eine Antwort entwerfen.
- **Kalender nach Absender und Thema:** Regeln nach Absender, Stichwort oder KI-Beschreibung legen fest, in welchem
  Kalender, welcher Liste oder welchem Ziel ein Eintrag landet. Die Regeln lassen sich auch nachträglich auf bestehende
  Termine anwenden.
- **Vorlagen** für Titel und Beschreibung von Terminen und Aufgaben.

### Orte und Adressen
- Aus „beim Italiener“ oder „zum Zahnarzt“ wird eine echte Adresse: über frühere Termine, den Standortverlauf auf dem
  Gerät und OpenStreetMap (Photon, Nominatim). Drei Modi von schnell bis gründlich.
- Bestehende Termine ohne vollständige Adresse können nachträglich ergänzt werden.
- Standortverlauf nur auf dem Gerät, wahlweise selten automatisch gemerkt oder aus der Google-Maps-Zeitachse importiert.
- Optional: Vorschlag für einen Termin, wenn eine Nachricht nur eine Adresse enthält (immer mit Rückfrage).

### Doppelte Termine
- Findet ähnliche Termine, auch über mehrere Kalender hinweg, und führt sie zusammen. Der beste Eintrag wird ergänzt.
- Unsichere Fälle kann eine KI einschätzen. Feiertage lassen sich ausnehmen.
- Zusammengeführte Termine bleiben 30 Tage wiederherstellbar.

### Bedienung und Alltag
- **Einrichtungsassistent** mit Konfigurations-Import, Assistenten für Quellen und Ziele, Präsentation „So funktioniert
  NotiToCal“ und einem Hinweis, wenn die Einrichtung noch nicht abgeschlossen ist.
- **Bestätigen oder verwerfen** direkt in der Benachrichtigung, Verlauf mit Bearbeiten, Erklärung, warum etwas (nicht)
  erkannt wurde.
- **Akku sparen:** Auswertung sofort, alle 15 Minuten, stündlich, alle 3 Stunden oder zu festen Uhrzeiten. Dringendes
  sofort, auf Wunsch nur im WLAN oder beim Laden.
- **Statistiken** mit Kennzahlen, gesparter Zeit und Aktivität.
- **Sicherung:** alle Einstellungen, Quellen, Ziele, Regeln und den Duplikat-Verlauf exportieren und wiederherstellen.
  Zugangsdaten und Orte nur verschlüsselt mit einem Passwort.
- **CSV-Export** der Nachrichten, Texterkennungen und Sprachnachrichten, auf Wunsch mit den erkannten Einträgen.
- **Selbsttest und Fehlerbericht:** Passwörter, Tokens und Telefonnummern werden darin automatisch entfernt.
- Material You mit dynamischen Farben, hell und dunkel, 7 Sprachen (Deutsch, Englisch, Französisch, Spanisch,
  Italienisch, Portugiesisch, Polnisch).

### Datenschutz
- Kein Konto, keine eigene Analyse, keine Werbung, keine eigene Cloud. Mit Regeln oder KI auf dem Gerät bleiben
  Nachrichten auf dem Handy.
- Absendernamen gehen nur auf Wunsch an die KI, Originaltexte nur auf Wunsch an Webhooks und den eigenen Server.
- Android-Backups sind ausgeschlossen. Die Lizenzen aller enthaltenen Komponenten stehen in der App.
