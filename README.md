# NotiToCal

**Turns notifications into appointments and tasks, automatically.** · [Deutsch weiter unten](#deutsch)

NotiToCal reads the notifications of the apps you choose (WhatsApp, Signal, Telegram, SMS, Gmail, Outlook, Teams …),
recognises appointments and to-dos with offline rules or an AI of your choice, and puts them into your calendar or task
app: automatically or after a one-tap confirmation. Screenshots and the transcripts Anti-Vocale makes of voice messages
work too.

Material You · 7 languages (DE, EN, FR, ES, IT, PT, PL) · privacy first · free software (GPL-3.0-or-later)

<p>
<img src="docs/screenshots/01-welcome.png" width="160" alt="Welcome" />
<img src="docs/screenshots/04-home.png" width="160" alt="Home with detected entries" />
<img src="docs/screenshots/06-notification.png" width="160" alt="Confirmation notification" />
<img src="docs/screenshots/05-entry.png" width="160" alt="Edit an entry" />
<img src="docs/screenshots/02-ai-engine.png" width="160" alt="AI engine" />
</p>

## Download

- 🌐 **Website: [notitocal.de](https://notitocal.de/)**
- 📱 **[Latest version](https://git.juliandigitalproducts.de/jdaniels/NotiToCal/releases/latest)**: two APKs with the version in the file name, `NotiToCal-Android-arm64-v8a-<version>.apk` (practically every phone since 2019) and `NotiToCal-Android-armeabi-v7a-<version>.apk` (older 32-bit devices), plus `NotiToCal-Server-<version>.zip` (PHP bridge for your own server, without `config.php`). Checksums are in `SHA256SUMS.txt`, signed with `SHA256SUMS.txt.minisig` (`minisign -Vm SHA256SUMS.txt -p minisign.pub`, key in the repository and at https://juliandigitalproducts.de/open/public/minisign.pub, then `sha256sum -c --ignore-missing SHA256SUMS.txt`).
- All versions: [Releases](https://git.juliandigitalproducts.de/jdaniels/NotiToCal/releases) · Source code: [git.juliandigitalproducts.de/jdaniels/NotiToCal](https://git.juliandigitalproducts.de/jdaniels/NotiToCal)

Android 12 or newer, ARM (64-bit `arm64-v8a` or 32-bit `armeabi-v7a`).

## What NotiToCal does

- **Sources:** notifications of the apps you pick, screenshots (text recognition on the device or as a picture to a vision model), voice messages through Anti-Vocale's transcripts, and any text from the share menu.
- **Recognition:** offline rules for 7 languages that understand "the day after tomorrow", "next Friday", time ranges and deadlines, or an AI on the device, as a service, in your own network or on your own server.
- **Destinations:** the phone calendar (Google, Samsung, Exchange, DAVx⁵ … without a login), Tasks.org / OpenTasks, Todoist, CalDAV (Nextcloud, iCloud, mailbox.org …), Notion, your own server with an ICS calendar subscription, a webhook (n8n, Home Assistant, Make, Zapier) and sharing to any app. Tasker, MacroDroid and Automate can receive entries too, see [docs/BUILD.md](docs/BUILD.md).
- **Strictness:** relaxed, balanced or strict, plus "add automatically" and "even when unsure". The advanced mode adds automatic / ask / off per type, quiet hours, blocked words and more.
- **Handling:** setup assistant, confirm or dismiss right in the notification, editable history, Material You with dynamic colours, light and dark.

## Ready in three steps

1. Install the APK and open it. The assistant guides you through everything.
2. Allow **notification access**. If Android says "restricted setting": *App info › ⋮ › Allow restricted settings*.
3. Choose apps, AI engine, destinations and strictness. Done.

## AI engines

- **Smart rules**: instant, offline, no data leaves the phone.
- **On-device AI**: download a model or import a `.task` file under *Settings › AI engine › Manage models*. Recommended: **Qwen 2.5 1.5B** (1.5 GB, 4 GB RAM or more); Gemma, Phi, DeepSeek and others are available. Gemma needs a Hugging Face token with the licence accepted.
- **AI service**: OpenAI, Claude, Gemini, xAI Grok, Mistral, Groq, OpenRouter, DeepSeek. The API key is stored encrypted with the Android Keystore.
- **AI in your own network**: Ollama, LM Studio, oMLX, llama.cpp, LocalAI, vLLM, e.g. `http://192.168.1.10:11434/v1`. Unencrypted `http://` only works in your own network, everything else needs HTTPS.
- **Your own server**: PHP + MySQL/MariaDB, holds the AI key and serves an ICS feed. Setup: [server/README.md](server/README.md).

A pre-filter only sends messages to the AI that look like an appointment or a task, which saves battery and money. If the AI fails, the rules take over.

## Day to day

**Battery:** notifications arrive immediately and are analysed in batches, by default three times a day at 8:00, 13:00 and 18:00, adjustable up to "immediately". Urgent messages ("in 20 minutes") are analysed right away; optionally only on Wi-Fi or only while charging.

**Calendar rules:** by sender, keyword or AI category, an entry goes to the matching calendar, task list, Todoist project, CalDAV or Notion destination.

**AI routines:** the *AI routine* destination hands each entry and its original message to an AI provider of your choice (Claude, Grok, ChatGPT, Gemini, local models), which runs your routine, for example preparing an agenda or drafting a reply. The answer arrives as a notification you can share.

**Voice messages:** the app **Anti-Vocale** does the transcription; NotiToCal imports its texts from the export folder and searches them for appointments and tasks.

**Appointments from addresses** (optional, off by default): if a message contains only a full address and no date, NotiToCal quietly suggests an appointment for today. It is never added automatically.

## Privacy

No account, no analytics of our own, no ads, no cloud of our own. With the rules or the on-device AI, messages do not leave the phone. Exception: Google ML Kit, which reads text in pictures on the phone, sends anonymous usage and performance statistics to Google according to Google (no pictures, no texts). The optional address lookup asks Photon, Nominatim and Overpass (place details and a position rounded to about 1 km only). Sender names only go to the AI if you allow it, original texts only go to webhooks and your own server if you allow it. Keys are encrypted with an Android Keystore key, Android backups are excluded. Details: [docs/privacy-policy.md](docs/privacy-policy.md).

Building, tests, CI and signing: [docs/BUILD.md](docs/BUILD.md).

## Lizenz / License

Versionen bis einschließlich v1.0.7: MIT. Ab der nächsten Version: GPL-3.0-or-later.

- **App:** [GNU GPL v3.0 or later](LICENSE) (`GPL-3.0-or-later`) © 2026 Julian Digital Products.
- **Server (`server/`):** [GNU AGPL v3.0 or later](server/LICENSE) (`AGPL-3.0-or-later`).
- **Zusätze nach § 7 / Additional terms (section 7):** [LICENSE-EXCEPTIONS.md](LICENSE-EXCEPTIONS.md) – Zusatzerlaubnis
  für die Kombination mit Google ML Kit, Google Play services, ODML image und MediaPipe Tasks GenAI sowie die Markenklausel.
- **Beiträge / Contributions:** nur mit CLA, siehe [CONTRIBUTING.md](CONTRIBUTING.md).

Versions up to and including v1.0.7: MIT. From the next version on: GPL-3.0-or-later (server: AGPL-3.0-or-later).
On-device models are downloaded from Hugging Face under their own licences (Qwen: Apache 2.0, Gemma: Gemma Terms of
Use). ML Kit text recognition and MediaPipe are © Google. The app lists all bundled libraries with their full license
texts under *Settings › Privacy and about › Licenses of all components*.

## Marken / Trademarks

Die Lizenz gewährt keine Rechte an den Namen „NotiToCal“ und „Julian Digital Products“ oder an Logos, Icons und anderen
Markenmerkmalen. Veränderte Versionen müssen unter anderem Namen und mit anderen Icons verbreitet werden, als verändert
gekennzeichnet sein und dürfen nicht den Eindruck erwecken, vom ursprünglichen Autor zu stammen oder von ihm unterstützt
zu werden. Bilder und Grafiken in diesem Repository sind, soweit nicht anders angegeben, nicht zur Nutzung außerhalb
dieses Programms lizenziert. Verbindlich ist der Wortlaut in [LICENSE-EXCEPTIONS.md](LICENSE-EXCEPTIONS.md).

The licence grants no rights to the names "NotiToCal" and "Julian Digital Products" or to the logos, icons and other
brand features; modified versions need a different name and icons. Binding wording: [LICENSE-EXCEPTIONS.md](LICENSE-EXCEPTIONS.md).

All product names and trademarks mentioned (WhatsApp, Telegram, Signal, Google, OpenAI, Anthropic and others) belong to
their owners; NotiToCal is not affiliated with or endorsed by them.

## Kontakt / Contact

Provider / imprint: [juliandigitalproducts.de/impressum](https://juliandigitalproducts.de/impressum) ·
Privacy policy: [docs/privacy-policy.md](docs/privacy-policy.md)

---

## Deutsch

**Aus Benachrichtigungen werden Termine und Aufgaben – automatisch.**

NotiToCal liest die Benachrichtigungen der Apps, die du auswählst (WhatsApp, Signal, Telegram, SMS, Gmail, Outlook, Teams …),
erkennt darin Termine und To-dos – mit Offline-Regeln oder einer KI deiner Wahl – und trägt sie in deinen Kalender oder
deine Aufgaben-App ein: automatisch oder nach einem Tipp zur Bestätigung. Screenshots und die Transkripte, die Anti-Vocale
aus Sprachnachrichten macht, funktionieren auch.

Material You · 7 Sprachen (DE, EN, FR, ES, IT, PT, PL) · Datenschutz zuerst · Freie Software (GPL-3.0-or-later)

### Download

- 🌐 **Website: [notitocal.de](https://notitocal.de/)**
- 📱 **[Neueste Version](https://git.juliandigitalproducts.de/jdaniels/NotiToCal/releases/latest)** – zwei APKs, der Dateiname enthält die Version: `NotiToCal-Android-arm64-v8a-<version>.apk` (praktisch jedes Handy seit 2019) und `NotiToCal-Android-armeabi-v7a-<version>.apk` (ältere 32-Bit-Geräte), sowie `NotiToCal-Server-<version>.zip` (PHP-Bridge für den eigenen Server ohne `config.php`). Prüfsummen in `SHA256SUMS.txt` mit Signatur `SHA256SUMS.txt.minisig` (`minisign -Vm SHA256SUMS.txt -p minisign.pub`, Schlüssel im Repository und unter https://juliandigitalproducts.de/open/public/minisign.pub, danach `sha256sum -c --ignore-missing SHA256SUMS.txt`).
- Alle Versionen: [Releases](https://git.juliandigitalproducts.de/jdaniels/NotiToCal/releases) · Quellcode: [git.juliandigitalproducts.de/jdaniels/NotiToCal](https://git.juliandigitalproducts.de/jdaniels/NotiToCal)

Android 12 oder neuer, ARM (64-bit `arm64-v8a` oder 32-bit `armeabi-v7a`).

### Was NotiToCal kann

- **Quellen:** Benachrichtigungen frei wählbarer Apps, Screenshots (Texterkennung auf dem Gerät oder als Bild an eine Vision-KI), Sprachnachrichten über die Transkripte von Anti-Vocale und beliebiger Text über das Teilen-Menü.
- **Erkennung:** Offline-Regeln für 7 Sprachen, die auch „übermorgen“, „nächsten Freitag“, „halb 4“, Zeiträume und Fristen verstehen – oder eine KI auf dem Gerät, als Dienst, im eigenen Netz oder auf dem eigenen Server.
- **Ziele:** Handy-Kalender (Google, Samsung, Exchange, DAVx⁵ … ohne Login), Tasks.org / OpenTasks, Todoist, CalDAV (Nextcloud, iCloud, mailbox.org …), Notion, eigener Server mit ICS-Kalender-Abo, Webhook (n8n, Home Assistant, Make, Zapier) und Teilen an jede App. Auch Tasker, MacroDroid und Automate können Einträge empfangen – Details in [docs/BUILD.md](docs/BUILD.md).
- **Strenge:** Locker / Ausgewogen / Streng, dazu „automatisch eintragen“ und „auch wenn unsicher“. Wer mehr will, stellt im erweiterten Modus fein ein, z. B. je Typ Automatisch / Fragen / Aus, Ruhezeiten oder Sperrwörter.
- **Bedienung:** Einrichtungsassistent, Bestätigen/Verwerfen direkt in der Benachrichtigung, Verlauf mit Bearbeiten, Material You mit dynamischen Farben, Hell/Dunkel.

### In drei Schritten startklar

1. APK installieren und öffnen – der Assistent führt durch alles.
2. **Benachrichtigungszugriff** erlauben. Meldet Android „eingeschränkte Einstellung“: *App-Info › ⋮ › Eingeschränkte Einstellungen zulassen*.
3. Apps, KI-Engine, Ziele und Strenge wählen – fertig.

### KI-Engines

- **Intelligente Regeln** – sofort, offline, keine Daten verlassen das Handy.
- **KI auf dem Gerät** – unter *Einstellungen › KI-Engine › Modelle verwalten* ein Modell laden oder eine `.task`-Datei importieren. Empfohlen: **Qwen 2.5 1.5B** (1,5 GB, ab 4 GB RAM); weitere Modelle wie Gemma, Phi oder DeepSeek sind wählbar. Gemma braucht ein Hugging-Face-Token mit akzeptierter Lizenz.
- **KI-Dienst** – OpenAI, Claude, Gemini, xAI Grok, Mistral, Groq, OpenRouter, DeepSeek. Der API-Schlüssel liegt verschlüsselt im Android Keystore.
- **KI im eigenen Netz** – Ollama, LM Studio, oMLX, llama.cpp, LocalAI, vLLM, z. B. `http://192.168.1.10:11434/v1`. Unverschlüsseltes `http://` geht nur im eigenen Netz, alles andere braucht HTTPS.
- **Eigener Server** – PHP + MySQL/MariaDB, hält den KI-Schlüssel und liefert einen ICS-Feed. Einrichtung: [server/README.md](server/README.md).

Ein Vorfilter schickt nur Nachrichten an die KI, die nach Termin oder Aufgabe aussehen – das spart Akku und Kosten. Fällt die KI aus, übernehmen die Regeln.

### Im Alltag

**Akku:** Benachrichtigungen kommen sofort an, ausgewertet wird gesammelt – standardmäßig 3× täglich um 8, 13 und 18 Uhr,
wählbar bis „sofort“. Dringendes („in 20 Minuten“) wird sofort ausgewertet; optional nur im WLAN oder nur beim Laden.

**Kalender-Regeln:** Nach Absender, Stichwort oder KI-Kategorie landet ein Eintrag im passenden Kalender, in der
passenden Aufgabenliste, im Todoist-Projekt, CalDAV- oder Notion-Ziel.

**KI-Routinen:** Das Ziel *KI-Routine* gibt jeden Eintrag samt Originalnachricht an einen KI-Anbieter deiner Wahl
(Claude, Grok, ChatGPT, Gemini, lokale Modelle), der deine Routine ausführt – etwa eine Agenda vorbereiten oder eine
Antwort entwerfen. Die Antwort kommt als Benachrichtigung zum Teilen.

**Sprachnachrichten:** Die Transkription übernimmt die App **Anti-Vocale**; NotiToCal importiert deren Texte aus dem
Export-Ordner automatisch und sucht darin nach Terminen und Aufgaben.

**Termine aus Adressen** (optional, Standard aus): Enthält eine Nachricht nur eine vollständige Adresse und kein Datum,
schlägt NotiToCal leise einen Termin für heute vor – nie ein automatischer Eintrag.

### Datenschutz

Kein Konto, keine eigene Analyse, keine Werbung, keine eigene Cloud. Mit Regeln oder KI auf dem Gerät verlassen
Nachrichten das Handy nicht. Ausnahme: Google ML Kit, das Text in Bildern auf dem Handy erkennt, sendet laut Google
anonyme Nutzungs- und Leistungsstatistiken an Google (keine Bilder, keine Texte). Die optionale Adresssuche fragt
Photon, Nominatim und Overpass (nur Ortsangaben und eine auf etwa 1 km gerundete Position). Absendernamen gehen nur auf
Wunsch an die KI, Originaltexte nur auf Wunsch an Webhooks und den eigenen Server. Schlüssel werden mit einem
Android-Keystore-Schlüssel verschlüsselt, Android-Backups sind ausgeschlossen. Details: [docs/privacy-policy.md](docs/privacy-policy.md).

Bauen, Tests, CI und Signatur: [docs/BUILD.md](docs/BUILD.md).
Signierschlüssel liegen in der internen Schlüsselablage (Einrichtungsassistent, nur Administratoren); die Android-Release-Schlüssel stammen vom Neustart am 12.11.2026 (Deskflow: seit 1.1.0 unverändert) und bleiben gleich; der minisign-Schlüssel ist seit 30.11.2026 neu.
