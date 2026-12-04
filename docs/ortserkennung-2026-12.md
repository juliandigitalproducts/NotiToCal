# Ortserkennung – Messung und Verbesserungen (Dezember 2026)

Stand 03.12.2026, Branch `optimierung-ortserkennung` (ab `main` 301a004). Master-Prompt 10, Schritt 3.

## Ablauf in der App

1. **Erkennung (Regeln):** `RuleEngine.extractLocation` – in dieser Reihenfolge: beschrifteter Ort („Ort:“, „Treffpunkt:“),
   Adresse/Raum (`places/PlaceText.address`, neu), Ort nach Präposition („im Café Lotte“, „@ Studio“), Kartenlink,
   Einladung „bei uns / bei mir“ → Name des Absenders.
2. **Prüfung (Modell):** `Hybrid.merge` übernimmt den Ort eines Modells nur, wenn er im Text steht
   (`PlaceText.modelPlaceInText`, neu: **alle** Wörter des Orts müssen vorkommen, Abkürzungen ausgeschrieben zählen mit;
   Online-Dienste wie „Zoom“ zählen nie). Sonst gilt der Ort der Regeln.
3. **Anreicherung:** `LocationEnricher.enrich` (nur mit eingeschalteter Ortsanreicherung):
   - neu zuerst `resolveOffline`: Online-Treffen ohne physischen Ort; implizite Orte („bei mir“, „zu dir“, „im Büro“,
     „bei Oma“) **nur** über gelernte Orte (`LocationMemory.recallPlace`; „zu dir“ = Zuhause, „im Büro“ = Arbeit aus dem
     Standortverlauf `PlaceStore.home()/work()`). Ohne gelernten Ort bleibt es beim Geschriebenen und es wird **nichts**
     online gesucht (`shouldSearchOnline`).
   - dann wie bisher: Art des Orts (`VenueKind`, „beim Italiener“), Straße ohne Stadt (Kandidatenstädte aus
     `LocationMemory`), Ortsname über Kalenderverlauf, Photon, Nominatim. Suchanfragen schreiben Abkürzungen aus
     („Goethestr.“ → „Goethestraße“, „Bhf.“ → „Bahnhof“, „12 Oak St.“ → „12 Oak Street“).
   - neu `learn`: Nennt eine Nachricht einen impliziten Ort zusammen mit einer vollständigen Adresse („Spieleabend bei
     mir, Ahornring 9, 04109 Leipzig“), wird die Adresse gelernt – „bei mir“ je Absender, „Büro“/„Oma“ … für alle.

## Messung

Test `app/src/test/java/de/juliandigitalproducts/notitocal/OrtserkennungTest.kt`, Bericht
`app/build/reports/ortserkennung.md`. 50 erfundene Nachrichten mit fest vorgegebenem Ort, ohne Netz: Regeln → (bei
Modellfällen) `Hybrid.merge` → `LocationEnricher.resolveOffline`. Die Online-Suche selbst ist nicht Teil der Messung;
dass implizite Orte und Online-Treffen nie gesucht werden, prüft `impliziteOrteWerdenNieGesucht` getrennt.

„Vorher“ wurde mit derselben Testklasse auf `main` gemessen (Ablauf ohne die neuen Funktionen, gleiche Erwartungen; in
einem temporären Worktree). Laufzeit: 1.000 Nachrichten aus festen Bausteinen (fester Zufall), Median aus 5 Läufen nach
dem Aufwärmen, JVM auf dem Mac; Werte schwanken zwischen Gradle-Läufen um etwa ±10 %, deshalb je mehrere Läufe.

### Trefferquote

| Gruppe | Vorher | Nachher |
|---|---|---|
| Abkürzungen (Str., Pl., Bhf., Hbf., St.) | 0/8 | 8/8 |
| Unvollständige Adressen | 1/7 | 7/7 |
| Länderformate (DE, AT, CH, UK, US) | 2/8 | 8/8 |
| Online-Treffen | 6/7 | 7/7 |
| Implizite Orte (gelernt / nicht gelernt) | 5/10 | 10/10 |
| Ort vom Modell | 2/4 | 4/4 |
| Gegenproben (kein Ort) | 3/6 | 6/6 |
| **Gesamt** | **19/50 (38 %)** | **50/50 (100 %)** |

Einordnung: Die Fälle wurden vor den Änderungen geschrieben und nie an die Ausgabe angepasst, die Änderungen zielen
aber genau auf diese Muster. 100 % auf eigenen Fällen sagen deshalb wenig über echte Nachrichten; unabhängige Kontrolle
sind der bestehende 78er-Test (`TerminErkennungTest`, unverändert bestanden) und der 50er-Test der Haupt-Session.

### Laufzeit (1.000 Nachrichten)

| | Vorher (Läufe) | Nachher (Läufe) |
|---|---|---|
| nur Ortsfunktionen | 51–57 ms | 62–68 ms |
| ganze Regel-Analyse + Ortslogik | 419–532 ms | 446–473 ms |

Die Ortsfunktionen allein brauchen etwa 0,06 ms je Nachricht (+15–20 % durch die zusätzlichen Adressmuster); in der
ganzen Analyse ist der Unterschied kleiner als die Schwankung zwischen Läufen. Netzabfragen (Photon/OSM, höchstens eine
je Sekunde) bleiben um Größenordnungen teurer – dort spart die Änderung, weil „Oma“, „Büro“, Absendernamen,
„Sonntag 15 Uhr“ und Online-Treffen nicht mehr gesucht werden.

### Wichtigste Abweichungen vorher

| Fall | Nachricht | erwartet | vorher |
|---|---|---|---|
| abk-01 | Treffen morgen 15 Uhr in der Goethestr. 12 | Goethestr. 12 | „Uhr in der Goethestr. 12“ |
| abk-03 | … am Bhf. Altona | Bhf. Altona | „Bhf“ |
| land-at | … Mariahilfer Straße 12, 1060 Wien | ganze Adresse | – |
| land-uk | … 14 Elm Road, Leeds LS6 2AB | ganze Adresse | – |
| land-us | … 350 Maple Ave, Springfield, IL 62704 | ganze Adresse | – |
| onl-05 | Jour fixe Montag 11 Uhr in Teams | – | „Teams“ |
| mod-02 | Essen beim Italiener Freitag 19 Uhr (Modell: „Pizzeria Roma“) | Italiener | – |
| mod-03 | … Hauptstraße 5 (Modell: „Hauptstraße 5, 10115 Berlin“) | Hauptstraße 5 | erfundene Stadt übernommen |
| geg-02 | Bin am Montag im Stress, … | – | „Stress“ |
| geg-05 | Bei mir passt Freitag 18 Uhr | – | „Mia“ (Absender) |
| geg-06 | Bring 2 Flaschen mit, Party Samstag 20 Uhr | – | „Bring 2“ |

Außerdem in `extractSearchQueries`: „Kaffee bei Oma am Sonntag 15 Uhr“ lieferte „Sonntag 15 Uhr“ als Suchbegriff für
Photon/OSM; Suchbegriffe enden jetzt vor dem ersten Datumswort.

## Änderungen

| Datei | Änderung |
|---|---|
| `places/PlaceText.kt` (neu) | Adressmuster DE/AT/CH (auch „Mariahilfer Straße“, „Rue du Marché“, Hausnummern „4-6“, „in Ulm“), UK-Postcode, US-State/ZIP mit „Apt“, Straßenecke, Raum am Satzteilanfang, „in 79098 Freiburg“; Online-Links/-Wörter; Nicht-Orte („im Stress“, „im Anschluss“, „am Telefon“); implizite Orte; Abkürzungen ausschreiben; Modellort-Prüfung |
| `analysis/RuleEngine.kt` (nur Ortsteil) | `STREET_ADDRESS` ersetzt durch `PlaceText.address`; Präpositionsorte mit „St.“, „Hbf.“, „Bhf.“ und Ende vor dem ersten Datumswort („Italiener Freitag“ → „Italiener“); `validLoc` verwirft Online-Dienste, Links und Nicht-Orte und lässt den Punkt von Abkürzungen stehen; „bei mir/uns“ + „passt/geht/ist …“ ist keine Einladung mehr |
| `analysis/Hybrid.kt` (nur Ortsteil) | Ortswert über `PlaceText.modelPlaceInText`; die Termin-ja/nein-Logik nutzt weiter die alte, lockere Prüfung (`modelMentions`), damit sich dort nichts ändert |
| `analysis/LocationEnricher.kt` | `resolveOffline`, `shouldSearchOnline`, `learn`; keine Suche für implizite Orte/Online-Treffen; Suchbegriffe ohne Datumsteil; Abkürzungen ausgeschrieben an Photon/Nominatim |
| `analysis/LocationMemory.kt` | gelernte Orte `learnPlace` / `recallPlace` („home“ je Absender) |
| `places/PlaceStore.kt` | `work()` wie `home()` |

Wirkung auf den 78er-Test (`TerminErkennungTest`): nur msg-04 ändert den Ort von „in unserer Filiale“ zu „Marktplatz 3“
(besser); alle Fälle bestehen weiter. Hinweis für den 50er-Test: der Ort fließt in den Titel ein (`TitleBuilder`), Titel
können sich dadurch dort ändern, wo vorher ein falscher Ort erkannt wurde.

## Offene Punkte

- **Gelernte Orte nur im Arbeitsspeicher:** wie die bestehende Städte-Erinnerung in `LocationMemory`. Dauerhaft sind nur
  Zuhause/Arbeit aus dem Standortverlauf. Für eine dauerhafte Speicherung müsste sie in die Sicherung aufgenommen und in
  der Datenschutzerklärung erwähnt werden – Entscheidung des Nutzers.
- Implizite Orte werden nur bei eingeschalteter Ortsanreicherung aufgelöst (sie hängen in `enrich`). Offline wird die
  Anreicherung wie bisher verschoben (`Deferred`), damit auch die Auflösung gelernter Orte.
- „im Büro“ gilt immer als Arbeitsplatz des Nutzers, auch wenn eine andere Person von ihrem Büro schreibt.
- „bei Oma im Café Lotte“: die Regeln nehmen den ersten Ort („Oma“); der gelernte Ort für Oma würde dann statt des Cafés
  eingesetzt. Selten, nicht abgedeckt.
- Mehrsprachig nur DE/EN (und Romanisch für Straßennamen vorn). Die neuen Sprachen (JA/ZH/RU/TR) haben keine eigenen
  Adressmuster und Wörter für implizite Orte.
- Englisches „St.“ vor einem Namen („St. Paul's“) wird für die Suche nicht ausgeschrieben, nur nach einem Straßennamen.
- Zweiwortige Straßen ohne Endung („Am Markt 3“, „Unter den Linden 5“) werden wie vorher nur über die Präposition bzw.
  gar nicht erkannt.
