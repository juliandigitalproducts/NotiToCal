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
