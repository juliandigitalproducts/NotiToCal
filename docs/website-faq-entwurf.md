# Website-FAQ notitocal.de – Entwurf (Schritt 5)

Stand: 03.12.2026, Branch `website-faq-entwurf` (ab `main` 301a004). **Nichts davon ist live.** Die Seite wurde weder
geändert noch als Entwurf in WordPress gespeichert.

- Sicherung der Live-Seite (ID 6, Stand `modified` 28.11.2026 16:34): `~/Documents/AI/EINRICHTUNGSASSISTENT/websites/bestand/notitocal-id6-20261203.html`
  (Block-Markup aus `content.raw`, ein WPVibe-Lesezugriff).
- Fertiges Block-Markup für den neuen FAQ-Abschnitt: [`website-faq-entwurf.blocks.html`](website-faq-entwurf.blocks.html).
- Quellen für alle Aussagen: `README.md`, `CHANGELOG.md` (inkl. 0.1.9), `docs/privacy-policy.md`, Texte in
  `tools/i18n/de.py`, `analysis/StyleTemplates.kt`, `data/Settings.kt` – jeweils Stand `main` 301a004.

Platzhalter sind so markiert: **`[[PLATZHALTER: …]]`**. Die Haupt-Session füllt sie nach dem Merge der parallelen
Branches (`i18n-oberflaeche`, `erkennung-neue-sprachen`, `optimierung-ortserkennung`, `optimierung-stile-i18n`) und
entfernt diese Hinweise. Im Block-Markup stehen dieselben Platzhalter wörtlich, damit sie vor dem Einspielen auffallen.

---

## 1. Probleme der bestehenden FAQ (und direkt daneben auf Seite 6)

Geprüft am 03.12.2026 per `curl` (Links), im Browser-Pane bei 375 × 812 px und 1920 × 1080 px.

### Inhalt der FAQ

| # | Problem | Schwere | Vorschlag |
|---|---|---|---|
| F1 | **„Welche Android-Version brauche ich?“ hat die falsche Antwort** – dort steht die Sprachliste („In sieben Sprachen …“). Kopierfehler. | hoch | Antwort: Android 12 oder neuer, ARM 64-bit (`arm64-v8a`) oder 32-bit (`armeabi-v7a`). |
| F2 | **Sprachen doppelt und veraltet:** „In welchen Sprachen funktioniert die Erkennung?“ nennt 7 Sprachen; dieselbe Liste steht fälschlich auch bei F1. Oberfläche und Erkennung werden nicht unterschieden. Mit 0.1.9 kommen neue Oberflächensprachen dazu, die Erkennung nicht zwingend im selben Umfang. | hoch | Eine Frage mit zwei getrennten Listen (Oberfläche / Erkennung mit Regeln), KI-Hinweis. |
| F3 | **„Verlassen meine Nachrichten das Handy?“ ist unvollständig:** Es fehlen die Ausnahme Google ML Kit (Nutzungsstatistik an Google), die Adresssuche (Photon/Nominatim/Overpass, nur Ortstext und ~1 km gerundete Position) und der Modell-Download von Hugging Face. Laut `privacy-policy.md` gehören diese dazu. | mittel | Antwort ergänzen, auf die Datenschutzerklärung der App verlinken. |
| F4 | **„Brauche ich ein Konto oder einen API-Schlüssel?“**: Gemma-Modelle brauchen ein Hugging-Face-Token, KI im eigenen Netz braucht meist keinen Schlüssel – fehlt. | niedrig | Ergänzen. |
| F5 | Doppelte Information „eingeschränkte Einstellung“ in FAQ und Schritt 2 – unschädlich, darf bleiben. | – | behalten |
| F6 | **Inhaltliche Lücken:** keine Fragen zu Stilen, Ortserkennung, Offline-Betrieb, Sicherung/Gerätewechsel, Kosten, Installation/Update der APK und Prüfsummen, Aufgaben statt Termine, Gruppenchats, Strenge, Akku, iPhone. | mittel | neue Fragen (Abschnitt 2). |
| F7 | 6 Fragen ohne Gliederung; mit 20+ Fragen wird die Liste lang. | niedrig | in Gruppen mit Zwischenüberschrift (`core/heading` H3) teilen. |

### Links und Downloads auf Seite 6 (nicht FAQ, aber derselbe Abschnitt der Arbeit)

| # | Fundstelle | Ergebnis | Vorschlag |
|---|---|---|---|
| L1 | Hero-Button und Download-Button „APK herunterladen“ → `https://github.com/juliandigitalproducts/NotiToCal/releases/latest/download/NotiToCal-android.apk` | **404** (Datei heißt nicht so) | `…/releases/latest/download/NotiToCal-Android-arm64-v8a.apk` (geprüft: 206/200, versionsloser Name, bleibt über Releases stabil). Für 32-bit zusätzlich `…/NotiToCal-Android-armeabi-v7a.apk`. |
| L2 | Download-Text „APK für Android 12 oder neuer (arm64-v8a)“, Hero-Fakten „64-Bit ARM“ | veraltet: seit 0.1.8 gibt es auch `armeabi-v7a` | „arm64-v8a oder armeabi-v7a (ältere 32-Bit-Geräte)“ |
| L3 | Kicker im Hero „Für Android 12+ · Kein Konto · 7 Sprachen“, Funktionskarte „Offline-Regeln in 7 Sprachen“ | wird mit 0.1.9 veraltet | „11 Sprachen“ (Oberfläche 11, Erkennung 11) |
| L4 | GitHub-Links (Repo, Releases) | **200** – GitHub ist inzwischen öffentlich (letztes Release v0.1.8 vom 01.12.2026). Die Vorgabe „GitHub als Platzhalter ohne Link“ aus WEBSITES-Doku Abschnitt 1/3 ist überholt. | Entscheidung Julian: GitHub als Hauptquelle für Downloads, Forgejo nur noch als „Quellcode (Spiegel)“? README verweist für Downloads noch auf Forgejo – Seite und README sollten dieselbe Quelle nennen. |
| L5 | Forgejo: Repo, `releases/latest` (→ v0.1.8), `privacy-policy.md` | 200 | ok |
| L6 | `/impressum/`, `/datenschutzerklaerung/`, `juliandigitalproducts.de/impressum` | 200 | ok |
| L7 | `docs/privacy-policy.md` (App, Abschnitt Contact) nennt **`https://notitocal.com/`** | nicht erreichbar (keine Antwort) | im App-Repo auf `https://notitocal.de/` ändern (Code-/Doku-Änderung, nicht Teil dieses Auftrags). Ebenso „GitHub: soon“ dort ist überholt. |
| L8 | WEBSITES-Doku Abschnitt 3 nennt „Version 1.0.5“ | Doku veraltet (Seite selbst nennt keine Version – gut so) | Doku nachziehen; auf der Seite weiterhin keine Versionsnummer fest eintragen. |

### Darstellung

- **375 px (Handy):** kein horizontaler Überlauf (`scrollWidth` = 375), Fragen 343 px breit, Tippfläche je Frage ~93 px
  hoch, Schrift 16,6 px, Seitenabstand 16 px. Antworttext blendet beim Öffnen per `ntc-fadeup` ein, danach gut lesbar
  (`#a6c4c6` auf dunklem Petrol). In Ordnung.
- **1920 px (großer Monitor):** Liste mittig, 780 px breit (`ntc-wrap--narrow`), Zeilenlänge angenehm, kein Überlauf.
  In Ordnung.
- **Hinweis für das neue Markup:** Das zentrale CSS setzt `.ntc-faq__item > :not(summary) { padding: 0 22px 20px }`.
  Mehrere Absätze bzw. Listen in einer Antwort bekommen dadurch je 20 px Abstand nach unten – passt. Für Listen in
  Antworten und für Gruppen-Überschriften fehlt noch CSS (Vorschlag in Abschnitt 4).
- Bekannt und nicht Teil der FAQ: doppelte H1 (Theme-Titel + Hero), siehe WEBSITES-Doku Abschnitt 3.

---

## 2. Neue FAQ – Text für Nutzer

Reihenfolge = Reihenfolge im Block-Markup. Gruppen-Überschriften als H3.

### Start und Installation

**Welche Android-Version brauche ich?**
Android 12 oder neuer auf einem Gerät mit ARM-Prozessor. Es gibt zwei APKs: `arm64-v8a` für praktisch jedes Handy seit
2019 und `armeabi-v7a` für ältere 32-Bit-Geräte.

**Gibt es NotiToCal im Play Store oder für das iPhone?**
Nein. NotiToCal gibt es als APK zum direkten Installieren, nur für Android. Jede Version steht mit Prüfsummen auf der
Release-Seite.

**Wie prüfe ich, ob die APK echt ist?**
Zu jedem Release gehört `SHA256SUMS.txt` mit der Signatur `SHA256SUMS.txt.minisig`. Prüfen mit
`minisign -Vm SHA256SUMS.txt -p minisign.pub` und danach `sha256sum -c --ignore-missing SHA256SUMS.txt`. Den
öffentlichen Schlüssel findest du im Repository und als „minisign.pub auf juliandigitalproducts.de“ (Link auf
`https://juliandigitalproducts.de/open/public/minisign.pub`; die lange URL bewusst nicht als Linktext, siehe Abschnitt 4).

**Android meldet „eingeschränkte Einstellung“. Was tun?** *(unverändert)*
Öffne App-Info › ⋮ › Eingeschränkte Einstellungen zulassen und erlaube danach den Benachrichtigungszugriff.

**Kostet NotiToCal etwas?**
Die App ist kostenlos und freie Software (GPL-3.0-or-later). Kosten entstehen nur, wenn du einen kostenpflichtigen
KI-Dienst nutzt – dann rechnet der Anbieter direkt mit dir ab. Der Vorfilter schickt nur Nachrichten an die KI, die nach
Termin oder Aufgabe aussehen.

### Erkennung, Stile und Workflows

**Woraus erkennt NotiToCal Termine?**
Aus den Benachrichtigungen der Apps, die du auswählst (z. B. WhatsApp, Signal, Telegram, Threema, SMS/RCS, Gmail,
Outlook, Teams, Slack, Discord), aus Screenshots, aus Transkripten von Sprachnachrichten (App Anti-Vocale), aus E-Mails
per IMAP (nur lesend), aus .ics-Dateien und aus Text oder Bildern, die du über „Teilen“ schickst.

**Termin oder Aufgabe – was macht NotiToCal daraus?**
Beides. Hat eine Nachricht eine Uhrzeit oder einen Zeitraum, wird sie ein Termin im Kalender. Eine Frist oder ein To-do
wird eine Aufgabe, z. B. in Tasks.org, OpenTasks, Todoist oder Notion. Für beide kannst du getrennt einstellen, ob sie
automatisch eingetragen, erst nachgefragt oder ignoriert werden.

**Was sind Stile?**
Ein Stil legt fest, wie Titel und Beschreibung eines Eintrags aussehen – ein Stil für Termine und einer für Aufgaben.
Zum Beispiel schlicht ohne Emoji, mit 📌 und dem Ort in der ersten Zeile, förmlich mit „Betreff / Ort / Notizen“, als
Fokusblock, oder bei Aufgaben mit ☐, „TODO:“ oder ⚡. Eine Live-Vorschau zeigt den Stil an einem eigenen Beispieltext.
Du findest sie unter Einstellungen › Stile.
Neu ab Version 0.1.9: „Gruppenchat“ (💬, der Ort oben, darunter, wer was geschrieben hat), „Übersicht“ (Uhrzeit, Ort und Notizen untereinander) und für Aufgaben „Mit Fälligkeit“ (⏰ mit Fälligkeitsdatum). Insgesamt gibt es 7 Stile für Termine und 6 für Aufgaben. Die Erkennung ist in jedem Stil gleich, der Stil ändert nur die Darstellung.

**Funktioniert das auch in Gruppenchats und über mehrere Nachrichten?**
Ja. Wird ein Treffen über mehrere Nachrichten abgesprochen („Freitag?“ – „lieber 18 Uhr“ – „im Café am Markt“), setzt
NotiToCal den Termin daraus zusammen und übernimmt die Nachrichten zum Plan mit Absender in die Notizen. Gruppenchats
kannst du auch ganz ausschließen oder für WhatsApp, SMS/RCS und Telegram nach Gruppen, Kontakten und Absendern filtern.

**Wie sieht der Titel eines erkannten Termins aus?**
Der Titel sagt, was, mit wem und wo – etwa „Kaffee mit Jonas im Café Mondschein“ statt eines abgeschnittenen
Chatsatzes. Namen erscheinen nur mit Vornamen; mit „Absender im Titel“ aus stehen gar keine Namen im Titel.

**Was passiert, wenn NotiToCal sich nicht sicher ist?**
Dann fragt die App per Benachrichtigung nach, du bestätigst oder verwirfst mit einem Tipp. Uhrzeiten, die nur geschätzt
sind („heute Abend“ → 19:00), werden nie automatisch eingetragen, und die Notiz sagt, dass die Zeit geschätzt ist. Wie
vorsichtig die App ist, stellst du mit der Strenge ein: Locker, Ausgewogen oder Streng – oder fein im erweiterten Modus.

### Sprachen

**In welchen Sprachen gibt es NotiToCal?**
Die **Oberfläche** gibt es auf Deutsch, Englisch, Französisch, Spanisch, Italienisch, Portugiesisch, Polnisch, Japanisch, Chinesisch (vereinfacht), Russisch und Türkisch..
NotiToCal folgt der Sprache deines Handys. Ab Android 13 kannst du für NotiToCal eine eigene Sprache wählen: in den Android-Einstellungen unter Apps › NotiToCal › Sprache oder direkt in der App unter Datenschutz & Info › Über › App-Sprache.

**In welchen Sprachen erkennt NotiToCal Termine?**
Die **Offline-Regeln** verstehen Datum und Uhrzeit auf Deutsch, Englisch, Französisch, Spanisch, Italienisch, Portugiesisch, Polnisch und ab Version 0.1.9 auch Japanisch, Chinesisch, Russisch und Türkisch. In den vier neuen Sprachen verstehen die Regeln die üblichen Datums- und Zeitangaben. Bei ungewöhnlichen Formulierungen hilft eine KI.,
auch Angaben wie „übermorgen“, „nächsten Freitag“ oder „halb 4“. Mit einer KI (auf dem Gerät, als Dienst oder im
eigenen Netz) hängt die Erkennung weiterer Sprachen vom gewählten Modell ab. Oberfläche und Erkennung sind unabhängig:
Eine Nachricht auf Englisch wird auch erkannt, wenn die App auf Deutsch eingestellt ist.

### Orte

**Wie kommt der Ort in den Termin?**
Steht eine Adresse in der Nachricht, wird sie übernommen. Bei unvollständigen Angaben wie „Café Central“ oder „beim
Italiener“ sucht NotiToCal die passende Adresse – zuerst in deinen früheren Terminen auf dem Handy, auf Wunsch im
Standortverlauf auf dem Gerät und, wenn erlaubt, online bei OpenStreetMap. Unter „Orte automatisch ermitteln“ wählst
du zwischen Schnell (nur Algorithmus), Mittel (KI nur bei Unsicherheit) und Gründlich (Algorithmus + KI). Bestehende
Termine ohne vollständige Adresse lassen sich nachträglich ergänzen.
Seit Version 0.1.9 erkennt NotiToCal auch Abkürzungen wie „Str.“, „Bhf.“ oder „Hbf.“, Adressen aus Deutschland, Österreich, der Schweiz, Großbritannien und den USA, Räume wie „Raum 2.14“ und ein Lokal vor der Adresse („Café Lotte, Hauptstr. 3“). Ein Online-Treffen bekommt keinen erfundenen Ort.

**Rät NotiToCal Orte wie „bei mir“ oder „im Büro“?**
Nein. Solche Angaben werden nur über Orte aufgelöst, die die App von dir kennt. Ein Ort, den eine KI vorschlägt, der
aber nicht in der Nachricht steht, wird verworfen.
Solche Angaben sucht NotiToCal auch nie im Internet. Kennt die App den Ort noch nicht, bleibt im Termin das, was in der Nachricht steht.

**Was ist der Standortverlauf und brauche ich ihn?**
Er ist optional und standardmäßig aus. Eingeschaltet merkt sich NotiToCal etwa einmal pro gewähltem Intervall deine
ungefähre Position, damit „beim Italiener“ zu dem Italiener wird, zu dem du wirklich gehst. Alternativ kannst du einen
Export der Google-Maps-Zeitachse importieren. Der Verlauf bleibt nur auf dem Handy, du kannst ihn jederzeit löschen.

### Datenschutz und Offline

**Verlassen meine Nachrichten das Handy?**
Mit den Offline-Regeln oder der KI auf dem Gerät nicht. Wählst du einen KI-Dienst oder eine KI auf einem eigenen Server,
gehen die Nachrichteninhalte an genau diesen Dienst – auch Nachrichten anderer Menschen, für die du dann verantwortlich
bist. Zwei Ausnahmen, die du kennen solltest: Google ML Kit, das Text in Bildern auf dem Handy erkennt, sendet laut
Google anonyme Nutzungsstatistiken an Google (keine Bilder, keine Texte). Und die Adresssuche fragt bei OpenStreetMap-
Diensten nur nach dem Ortstext und einer auf etwa 1 km gerundeten Position – nie nach Nachrichtentext oder Absender.
Details stehen in der Datenschutzerklärung der App.

**Funktioniert NotiToCal ohne Internet?**
Ja, mit den Offline-Regeln und der KI auf dem Gerät. Nur das einmalige Herunterladen eines Modells braucht Internet
(von Hugging Face). Die Online-Adresssuche ist bei diesen beiden Engines aus, solange du „Online-Ortssuche trotz lokaler
Engine“ nicht einschaltest. Bist du gerade offline, holt die App eine erlaubte Adresssuche nach, sobald wieder eine
Verbindung besteht.

**Brauche ich ein Konto oder einen API-Schlüssel?**
Ein Konto gibt es nicht. Die Offline-Regeln funktionieren sofort. Einen eigenen API-Schlüssel brauchst du nur für
KI-Dienste wie OpenAI, Claude, Gemini, Mistral oder DeepSeek; er wird mit einem Schlüssel im Android Keystore
verschlüsselt gespeichert. Eine KI im eigenen Netz (z. B. Ollama, LM Studio) braucht meist keinen. Für Gemma-Modelle
auf dem Gerät brauchst du ein Hugging-Face-Token mit akzeptierter Lizenz.

**Welche KI auf dem Gerät ist empfohlen?**
Qwen 2.5 1.5B (etwa 1,5 GB, ab 4 GB Arbeitsspeicher). Weitere Modelle wie Gemma, Phi oder DeepSeek sind wählbar, eigene
`.task`-Dateien lassen sich importieren.

**Sammelt NotiToCal Daten über mich?**
Nein. Kein Konto, keine eigene Analyse, keine Werbung, keine eigene Cloud. Absendernamen gehen nur an eine KI, wenn du
„Absendernamen an die KI senden“ einschaltest; Originaltexte gehen nur auf Wunsch an Webhooks und den eigenen Server.
Android-Backups der App-Daten sind ausgeschlossen.

### Sicherung und Gerätewechsel

**Wie sichere ich meine Einstellungen?**
Unter Einstellungen › Diagnose & Sicherung › Exportieren. Einstellungen, Quellen, Ziele und Regeln sind immer dabei.
Zugangsdaten, Standortverlauf, Nachrichtenverlauf, Duplikat-Verlauf, Widget-Einstellungen, Screenshots und
On-Device-Modelle wählst du einzeln dazu. Zugangsdaten, Standort- und Nachrichtenverlauf sowie Bilder werden nur mit
deinem Sicherungspasswort verschlüsselt gespeichert. Modelle werden nicht verschlüsselt.
Die Auswahl der Teile gibt es ab Version 0.1.9.

**Wie ziehe ich auf ein neues Handy um?**
NotiToCal auf dem neuen Gerät installieren und die Sicherung einspielen – im Einrichtungsassistenten oder unter
Einstellungen › Diagnose & Sicherung. Die App zeigt, was die Sicherung enthält, und du übernimmst nur die Teile, die du
willst; abgewählte Teile bleiben auf dem Gerät, wie sie sind. Mit Nachrichtenverlauf sind Statistik und Startseite
danach wieder da. Zweimal einspielen erzeugt keine doppelten Einträge, und wiederhergestellte Nachrichten werden nicht
erneut in den Kalender eingetragen.

**Warum ist meine Sicherung eine ZIP-Datei?**
Mit Screenshots oder Modellen wird die Sicherung eine ZIP-Datei, sonst bleibt sie eine JSON-Datei. ZIP-Sicherungen kann
erst die neue Version einlesen, NotiToCal 0.1.8 und älter nicht.

**Kann ich eine Sicherung aus CalNotifAI oder einer älteren Version einspielen?**
Ja. Sicherungen aus der Vorgänger-App CalNotifAI und aus älteren NotiToCal-Versionen werden beim Einspielen automatisch
umgewandelt. Sie enthalten keinen Nachrichtenverlauf – Statistik und Startseite beginnen dann leer, und die App sagt
das. Ist eine Datei keine lesbare Sicherung, ändert die App nichts.

---

## 3. Bewusst nicht aufgenommen

- Keine Versionsnummer im Fließtext außer dem Hinweis zu ZIP/0.1.8 (der ist für Nutzer wichtig).
- Keine Aussagen zu Akkulaufzeit in Zahlen, Erkennungsquoten oder Geschwindigkeit – nicht belegt.
- Kein Hinweis auf Google Play (es gibt keinen Eintrag).
- Ortserkennung: nur, was in `privacy-policy.md`/CHANGELOG 0.1.8 steht; Neues erst nach Merge (Platzhalter).

## 4. Hinweise zum Einspielen (für die Haupt-Session, nach Julians Ja)

1. Platzhalter füllen bzw. Absätze mit unbestätigten Aussagen streichen. Suche: `[[PLATZHALTER`.
2. Im gesicherten Markup den Block `<!-- wp:group {"tagName":"section","anchor":"faq" … -->` bis zum zugehörigen
   `<!-- /wp:group -->` vor `"anchor":"download"` durch `website-faq-entwurf.blocks.html` ersetzen. Per WPVibe am
   sparsamsten als **ein** `content/edit`-Aufruf mit `edits` (FAQ-Abschnitt + L1/L2/L3 in einem Batch).
3. Zentrales CSS (Customizer, Post 12) um diese Regeln ergänzen – noch nicht angewendet:

   ```css
   .ntc-faq__group { margin: 28px 0 4px; font-size: 1rem; letter-spacing: .04em; text-transform: uppercase; color: var(--ntc-muted); }
   .ntc-faq__group:first-child { margin-top: 0; }
   .ntc-faq__item { min-width: 0; }
   .ntc-faq__item ul.wp-block-list { padding-left: 44px; margin: 0; }
   .ntc-faq__item code { font-size: .9em; }
   .ntc-faq__item a, .ntc-faq__item code { overflow-wrap: anywhere; }
   ```

   Im Browser-Pane (375 px, Live-CSS + diese Regeln per Test-Stylesheet, nur lokal im Browser) geprüft: Ohne
   `min-width: 0` und `overflow-wrap` macht ein langes Wort (URL als Linktext, minisign-Befehl) das Grid breiter als
   den Bildschirm, alle FAQ-Karten ragen dann rechts heraus. Mit den Regeln bleiben die Karten 343 px breit, Befehle
   brechen sauber um, Gruppen-Überschriften erscheinen in Versalien in `--ntc-muted`.
4. Nach dem Einspielen erneut bei 375 px und ≥ 1920 px prüfen; `prefers-reduced-motion` bleibt durch das bestehende CSS
   abgedeckt (keine neuen Animationen).
5. Optional: `FAQPage`-Strukturdaten über ein SEO-Plugin – nicht Teil dieses Entwurfs.
