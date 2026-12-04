# Play-Store-Test: Anmeldung über notitocal.de – Entwurf

Stand: 04.12.2026, Branch `website-faq-entwurf`. **Nichts davon ist live.** Es wurde nichts in WordPress gespeichert
und kein Formular angelegt.

- Block-Markup: [`website-play-test-entwurf.blocks.html`](website-play-test-entwurf.blocks.html) (drei Teile, siehe Abschnitt 4).
- Formular (angelegt 04.12.2026): https://docs.google.com/forms/d/e/1FAIpQLSc6dIMv11s51sMnxO-U3wGdZxaP_j1WclhG9bE63vG2le1NVQ/viewform – im Block-Markup eingesetzt. Platzhalter noch: **`[[LÖSCHFRIST]]`** im Datenschutz-Zusatz.

---

## 1. Was auf der Website schon da ist

Ein WPVibe-Lesezugriff (`GET /wp/v2/plugins`, 04.12.2026):

| Plugin | Status |
|---|---|
| Cache Enabler 1.8.17 | aktiv |
| Complianz GDPR/CCPA 7.5.9 | aktiv |
| Modern Image Formats 2.7.1 | aktiv |
| Site Kit by Google 1.193.0 | aktiv |
| Strato Assistant 7.3.0 | aktiv |
| Vibe AI 1.25.0 (WPVibe) | aktiv |
| Akismet, Hello Dolly, Regenerate Thumbnails | inaktiv |

**Kein Formular-Plugin** (weder Contact Form 7 noch WPForms, Fluent Forms oder Jetpack). Weg (b) braucht also ein
neues Plugin.

Nebenbefund: **Site Kit by Google** ist aktiv. Falls darüber Google Analytics oder Tag Manager eingebunden ist, muss
das in der Datenschutzerklärung und in Complianz stehen. Das habe ich nicht geprüft, weil es nicht zu diesem Auftrag
gehört.

## 2. Vergleich der beiden Wege

| | (a) Google Formular → Google Tabellen | (b) WordPress-Formular per Mail |
|---|---|---|
| Neues Plugin | nein | ja (z. B. Contact Form 7 oder Fluent Forms) |
| Auf der Website | nur ein Button-Link, native Blöcke | Formular-Block bzw. Shortcode-Block des Plugins; CF7 bringt sein eigenes Markup mit, gestalten nur über zusätzliches CSS |
| Custom-HTML | keins | keins nötig, Optik aber schwer an `ntc-*` anzupassen |
| Wo die Einträge landen | Google Tabelle (eine Zeile pro Anmeldung, sortier- und exportierbar), dazu auf Wunsch eine Mail je neuer Antwort | Mail-Postfach; Speicherung in WordPress nur mit Zusatz-Plugin (z. B. Flamingo) |
| Zuverlässige Zustellung | Google übernimmt das | WordPress schickt über PHP `mail()` bei STRATO: Mails landen oft im Spam oder kommen nicht an. Sauber erst mit SMTP-Plugin und Postfach-Zugangsdaten |
| Spam-Schutz | Google (optional: Anmeldung mit Google-Konto erzwingen) | eigenes Captcha bzw. Honeypot nötig, Akismet ist inaktiv |
| Für den Play-Test | Spalte mit E-Mails direkt in die Testerliste der Play Console kopieren | E-Mails aus einzelnen Mails heraussuchen |
| Wartung und Sicherheit | keine auf der Website | ein weiteres Plugin mit Updates (Update-Regeln: Features 7 Tage Wartezeit) |
| Datenschutz | Daten liegen bei Google (USA, Data Privacy Framework). Mit privatem Google-Konto gibt es keinen Auftragsverarbeitungsvertrag, mit Google Workspace schon | Daten bleiben bei STRATO bzw. im eigenen Postfach |
| Cookies auf notitocal.de | keine, nur ein Link. **Nicht als iframe einbetten**, sonst setzt Google Cookies und Complianz müsste das blockieren | keine (je nach Captcha) |
| Aufwand für Julian | Formular einmal anlegen (~15 min, Anleitung unten) | Plugin, SMTP und Spam-Schutz einrichten und testen |

**Empfehlung: (a) Google Formular.** Das passt zu den Website-Vorgaben (native Blöcke, kein Custom-HTML), braucht
kein neues Plugin und keinen Mailversand über WordPress. Außerdem landen die E-Mails gleich in einer Liste, die man
für die Play Console braucht. Der einzige echte Nachteil ist, dass die Daten bei Google liegen. Für eine
Testeranmeldung, die ohnehin bei Google Play landet, halte ich das für vertretbar. Im Datenschutz-Zusatz (Abschnitt 5)
wird es offen gesagt.

## 3. Anleitung: Google Formular anlegen (macht Julian selbst)

Die Bezeichnungen in Google Formulare können je nach Version leicht abweichen.

**Vorab zu Google Play:** Für einen geschlossenen Test trägst du in der Play Console die E-Mail-Adressen der
Google-Konten ein, mit denen die Tester den Play Store nutzen (Testen › Geschlossener Test › Tester, als E-Mail-Liste
oder Google Group). Danach muss jeder Tester einmal über den Opt-in-Link zustimmen. Für neue private Entwicklerkonten
verlangt Google außerdem eine Mindestzahl von Testern über mehrere Wochen (Stand meines Wissens 12 Tester, 14 Tage
lang), bevor die App in Produktion darf. **Bitte die aktuelle Zahl in der Play Console prüfen.** Ich habe sie nicht
geprüft.

### Schnellweg: Formular mit Gemini anlegen lassen

In Google Formulare unter „Hilf mir beim Erstellen eines Formulars“ (Gemini) oder in Gemini selbst diesen Prompt einfügen:

```text
Erstelle ein Google Formular auf Deutsch mit dem Titel „NotiToCal – Anmeldung zum Play-Store-Test“.

Beschreibung des Formulars:
„Melde dich hier für den geschlossenen Test von NotiToCal im Google Play Store an. Gib bitte die E-Mail-Adresse des Google-Kontos an, mit dem du den Play Store auf deinem Android-Handy nutzt – nur damit kann Google dich als Tester freischalten. Wir verwenden die Adresse ausschließlich für die Einladung zum Test und für Rückfragen dazu und löschen sie nach dem Test. Datenschutzerklärung: https://notitocal.de/datenschutzerklaerung/“

Fragen in dieser Reihenfolge:
1. Kurzantwort, Pflichtfeld: „E-Mail-Adresse deines Google-Kontos (Play Store)“. Beschreibung: „Die Adresse, mit der du im Play Store angemeldet bist (meist …@gmail.com).“ Antwortvalidierung: Text → E-Mail-Adresse, Fehlermeldung „Bitte eine gültige E-Mail-Adresse eingeben.“
2. Kurzantwort, optional: „Gerät und Android-Version (z. B. Pixel 7, Android 15)“. Beschreibung: „Hilft uns beim Testen. NotiToCal braucht Android 12 oder neuer.“
3. Kästchen (Checkbox), Pflichtfeld, Titel „Einwilligung“, genau eine Option: „Ich bin einverstanden, dass meine Angaben für die Einladung zum Play-Store-Test von NotiToCal und für Rückfragen zum Test verwendet werden. Ich kann die Einwilligung jederzeit per E-Mail widerrufen.“
4. Nur Titel und Beschreibung (keine Frage), Titel „Datenschutz“: „Die Angaben werden in Google Formulare und Google Tabellen gespeichert und nach dem Test gelöscht. Datenschutzerklärung: https://notitocal.de/datenschutzerklaerung/“

Keine weiteren Fragen hinzufügen, keine Namen, Telefonnummern oder Adressen abfragen.
Bestätigungsnachricht nach dem Absenden: „Danke! Du bekommst eine Einladung, sobald der Test startet. Bitte bestätige sie mit dem Google-Konto, das du angegeben hast.“
```

Gemini erledigt nicht alles zuverlässig. Danach selbst prüfen bzw. einstellen:

1. Frage 1 ist Pflichtfeld und hat die E-Mail-Prüfung (⋮ › Antwortvalidierung).
2. Einstellungen › Antworten: „E-Mail-Adressen erfassen“ → „Nicht erfassen“, „Auf 1 Antwort beschränken“ aus.
3. Antworten mit Google Tabellen verknüpfen (Schritt 6 unten).
4. Mail bei neuen Antworten einschalten (Schritt 8 unten).
5. Link holen und mit einer Testanmeldung im privaten Fenster prüfen (Schritte 9–10 unten).

### Formular anlegen

1. https://forms.google.com öffnen, mit dem Google-Konto anmelden, das die Antworten bekommen soll → **Leeres Formular**.
2. **Titel:** „NotiToCal – Anmeldung zum Play-Store-Test“.
   **Beschreibung (Vorschlag):**
   > Melde dich hier für den geschlossenen Test von NotiToCal im Google Play Store an. Gib bitte die E-Mail-Adresse
   > des Google-Kontos an, mit dem du den Play Store auf deinem Android-Handy nutzt. Nur damit kann Google dich als
   > Tester freischalten. Wir verwenden die Adresse ausschließlich für die Einladung zum Test und für Rückfragen dazu
   > und löschen sie nach dem Test. Details: https://notitocal.de/datenschutzerklaerung/
3. **Einstellungen (Zahnrad bzw. Tab „Einstellungen“) › Antworten:**
   - **„E-Mail-Adressen erfassen“ → „Nicht erfassen“.** Die Adresse kommt über die eigene Pflichtfrage (Schritt 4),
     damit Tester auch eine andere Adresse angeben können als die, mit der sie gerade im Browser angemeldet sind.
     (Alternative: „Verifiziert“ übernimmt die Adresse des angemeldeten Google-Kontos automatisch, zwingt aber jeden zur
     Anmeldung bei Google.)
   - „Auf 1 Antwort beschränken“: **aus** (sonst ist eine Anmeldung bei Google Pflicht).
   - „Kopie der Antworten an Befragte senden“: optional „Auf Anfrage“.
4. **Fragen:**

   | # | Fragetyp | Text | Pflicht | Einstellung |
   |---|---|---|---|---|
   | 1 | Kurzantwort | **E-Mail-Adresse deines Google-Kontos (Play Store)** | ja | ⋮ › **Antwortvalidierung** → „Text“ → „E-Mail-Adresse“, Fehlertext: „Bitte eine gültige E-Mail-Adresse eingeben.“ Hilfetext: „Die Adresse, mit der du im Play Store angemeldet bist (meist …@gmail.com).“ |
   | 2 | Kurzantwort | Gerät und Android-Version (z. B. Pixel 7, Android 15) | nein | Hilfetext: „Hilft uns beim Testen. NotiToCal braucht Android 12 oder neuer.“ |
   | 3 | Kästchen (Checkbox) | Einwilligung | ja | eine Option: „Ich bin einverstanden, dass meine Angaben für die Einladung zum Play-Store-Test von NotiToCal und für Rückfragen zum Test verwendet werden. Ich kann die Einwilligung jederzeit per E-Mail widerrufen.“ |
   | 4 | Titel und Beschreibung (kein Fragefeld) | Datenschutz | – | „Die Angaben werden in Google Formulare und Google Tabellen gespeichert und nach dem Test gelöscht. Datenschutzerklärung: https://notitocal.de/datenschutzerklaerung/“ |

5. **Einstellungen › Präsentation › Bestätigungsnachricht:**
   „Danke! Du bekommst eine Einladung, sobald der Test startet. Bitte bestätige sie mit dem Google-Konto, das du
   angegeben hast.“

### Antworten in Google Tabellen

6. Oben auf den Tab **„Antworten“** → **„In Google Tabellen verknüpfen“** (grünes Tabellen-Symbol) → „Neue Tabelle
   erstellen“ → Name „NotiToCal Play-Test Anmeldungen“ → **Erstellen**. Danach heißt der Knopf **„In Google Tabellen
   ansehen“**. Jede Anmeldung ist eine Zeile mit Zeitstempel.
7. Für die Play Console: Spalte „E-Mail-Adresse deines Google-Kontos“ markieren, kopieren und in die Testerliste
   einfügen (Komma- oder zeilengetrennt).

### Mail bei neuen Antworten

8. Tab **„Antworten“** → **⋮** (drei Punkte rechts) → **„E-Mail-Benachrichtigungen für neue Antworten erhalten“**
   anhaken. Die Mail geht an das Google-Konto, dem das Formular gehört. Sie sagt nur, dass es eine neue Antwort gibt,
   der Inhalt steht in der Tabelle.

### Link holen und prüfen

9. Oben rechts **„Senden“** → Link-Symbol (🔗) → optional „URL kürzen“ → **Kopieren**. Diesen Link der Haupt-Session
   geben (erledigt: im Block-Markup eingesetzt).
10. Den Link in einem privaten Browserfenster öffnen (ohne Google-Anmeldung) und eine Testanmeldung abschicken. Prüfen,
    ob sie in der Tabelle steht und die Mail ankommt. Die Testzeile danach löschen.

### Nach dem Test

11. Tabelle und Antworten löschen (Antworten › ⋮ › „Alle Antworten löschen“, Tabelle in Google Drive in den Papierkorb
    und den Papierkorb leeren). Das Formular auf „Antworten werden nicht akzeptiert“ stellen oder löschen. Den Button
    auf der Website entfernen.

## 4. Block-Markup (Entwurf)

`website-play-test-entwurf.blocks.html` enthält drei Teile, jeweils mit Kommentar markiert:

1. **Eigener Abschnitt `#play-test`** (Kicker, H2, Text, Button, Hinweis mit Link auf die Datenschutzerklärung).
   Er gehört zwischen FAQ und Download. Nur native Blöcke (`core/group`, `core/paragraph`, `core/heading`,
   `core/buttons`). Der Button öffnet das Formular in einem neuen Tab (`rel="noreferrer noopener"`).
2. **Zusätzlicher Button für die Download-Karte** (`ntc-btn--ghost`), wird in die vorhandene `core/buttons`-Gruppe
   eingefügt.
3. **FAQ-Frage** „Kann ich NotiToCal über Google Play testen?“ für die Gruppe „Start und Installation“ im FAQ-Entwurf.

CSS: Der Abschnitt nutzt nur vorhandene Klassen (`ntc-section`, `ntc-wrap`, `ntc-wrap--narrow`, `ntc-head`,
`ntc-kicker`, `ntc-h2`, `ntc-lead`, `ntc-cta`, `ntc-btn--primary`, `ntc-meta`). `ntc-playtest` ist nur ein Haken für
die beiden Regeln unten. Im Browser-Pane geprüft (Live-CSS, Abschnitt nur lokal eingefügt): Bei 375 px passt
alles, kein Überlauf. Bei 1920 px ist der Kopf zentriert, Button und Hinweis stehen aber links. Darum **diese zwei
Regeln im zentralen CSS ergänzen** (noch nicht angewendet):

```css
.ntc-playtest .ntc-head, .ntc-playtest .ntc-meta { text-align: center; }
.ntc-playtest .ntc-cta { justify-content: center; }
```

Nach dem Einspielen bei 375 px und ≥ 1920 px prüfen. Optional einen Menüeintrag „Testen“ (`/#play-test`) im
Header-Menü ergänzen (Site-Editor, nicht Teil von Seite 6).

## 5. Zusatz zur Datenschutzerklärung (Seite ID 3) – Entwurf

> **Hinweis:** Das ist ein Formulierungsvorschlag und keine Rechtsberatung. Bitte vor der Veröffentlichung prüfen bzw.
> prüfen lassen und mit dem übrigen Text der Datenschutzerklärung abgleichen (Nummerierung, Verantwortlicher,
> Abschnitt zu Google, Abschnitt zu den Rechten Betroffener).

### Anmeldung zum Test der App im Google Play Store

Auf dieser Website kannst du dich über einen Link für den geschlossenen Test unserer App NotiToCal im Google Play Store
anmelden. Die Anmeldung erfolgt nicht auf dieser Website, sondern über ein Formular des Dienstes Google Formulare.
Erst wenn du den Link anklickst, wird eine Verbindung zu Google hergestellt. Auf dieser Website selbst ist das
Formular nicht eingebunden.

**Welche Daten:** die E-Mail-Adresse deines Google-Kontos (Pflichtangabe), auf Wunsch Gerät und Android-Version sowie
deine Einwilligung mit Zeitpunkt der Anmeldung.

**Zweck:** Wir verwenden die Angaben ausschließlich, um dich als Tester in der Google Play Console einzutragen, dich zum
Test einzuladen und dich bei Fragen zum Test zu kontaktieren. Eine Weitergabe zu Werbezwecken findet nicht statt.

**Empfänger:** Die Angaben werden bei Google Formulare und in einer Tabelle bei Google Tabellen (Google Sheets)
gespeichert. Für die Einladung tragen wir deine E-Mail-Adresse außerdem in die Testerliste der Google Play Console ein.
Anbieter dieser Dienste ist die Google Ireland Limited, Gordon House, Barrow Street, Dublin 4, Irland. Dabei können
Daten auch an die Google LLC in den USA übermittelt werden. Google LLC ist nach dem EU-US Data Privacy Framework
zertifiziert. Für die Datenverarbeitung durch Google gilt zusätzlich dessen Datenschutzerklärung:
https://policies.google.com/privacy. Beim Aufruf des Formulars verarbeitet Google technische Daten wie deine
IP-Adresse und kann Cookies setzen.
**`[[PRÜFEN: Wird das Formular mit einem Google-Workspace-Konto (Auftragsverarbeitungsvertrag möglich) oder einem privaten Google-Konto betrieben? Formulierung zu Google als Auftragsverarbeiter bzw. eigenständig Verantwortlichem entsprechend anpassen.]]`**

**Rechtsgrundlage:** deine Einwilligung nach Art. 6 Abs. 1 lit. a DSGVO. Du kannst sie jederzeit mit Wirkung für die
Zukunft widerrufen, zum Beispiel per E-Mail an die im Impressum genannte Adresse. Die Rechtmäßigkeit der bis zum
Widerruf erfolgten Verarbeitung bleibt davon unberührt.

**Speicherdauer:** Wir löschen deine Angaben, sobald der Test beendet ist, spätestens jedoch **`[[LÖSCHFRIST, z. B. 6 Monate]]`**
nach deiner Anmeldung, oder sofort nach einem Widerruf. Das gilt für das Formular, die Tabelle und die Testerliste in
der Play Console.

**Freiwilligkeit:** Die Angaben sind freiwillig. Ohne die E-Mail-Adresse deines Google-Kontos können wir dich jedoch
nicht als Tester freischalten.

## 6. Offen / was Julian tun muss

1. ~~Google Formular anlegen~~ erledigt 04.12.2026 (Link eingesetzt). Testanmeldung im privaten Fenster machen, falls noch nicht geschehen.
2. Entscheiden: privates Google-Konto oder Google Workspace (wichtig für den Datenschutz-Zusatz), dazu die Löschfrist.
3. Datenschutz-Zusatz prüfen bzw. prüfen lassen.
4. Freigabe geben. Danach spielt die Haupt-Session Abschnitt und Button zusammen mit der FAQ in einem WPVibe-Aufruf
   ein, den Datenschutz-Zusatz in einem zweiten Aufruf (Seite 3).
5. In der Play Console prüfen, wie viele Tester für wie lange gerade verlangt werden.
