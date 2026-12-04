# Erkennungstest 03.12.2026 – 50 Fälle × alle 13 Stile

Stand: Branch `optimierung-stile-i18n`. Ausgangspunkt war `main` @ 0.1.8. Erst wurde gemessen, dann wurden die Fehler behoben und noch einmal gemessen.
Test: [`Erkennung50Test.kt`](../app/src/test/java/de/juliandigitalproducts/notitocal/Erkennung50Test.kt),
Fälle: [`faelle-50.json`](../app/src/test/resources/termin/faelle-50.json). Der Test schreibt bei jedem Lauf den Bericht
`app/build/reports/erkennung50.md`.

## Aufbau

- **52 Fälle**: 40 Einzelnachrichten und 12 Fälle aus mehreren Nachrichten, davon 5 Gruppenchats. Gemischt sind Deutsch,
  Englisch, Japanisch, Chinesisch, Russisch, Türkisch und Mischsprache. Abgedeckt sind Absage, Verschiebung, Korrektur, Ort im
  Nachtrag, Paket, E-Mail-Einladung, Aufgabe, Werbung, Code-SMS, Tippfehler, Wiederholung, ganztägig und Online-Termin. Alle
  Namen, Orte und Nummern sind erfunden.
- **Jeder Fall × 13 Stile** (7 Termin-, 6 Aufgaben-Stile) läuft durch die ganze Pipeline (`Pipeline.process`, Engine
  *Regeln*, App-Sprache Deutsch, „jetzt“ = Do 03.12.2026 10:00 Europe/Berlin), also **676 Durchläufe**. Bei mehreren
  Nachrichten gehen alle nacheinander mit ihrem Zeitabstand in die Pipeline.
- **Gewertet** wird, was am Ende im Verlauf aktiv ist (offen, eingetragen, teilweise eingetragen). Geprüft werden Art,
  genau ein Eintrag, Start, Ende, ganztägig, Fälligkeit, Titel (Stichwörter), Ort, Notiz, das Format des gewählten Stils und
  „kein falscher Termin“.
- **Schwellen im Test**: vollständig korrekt ≥ 80 %, Format 100 %, falsche Termine 0. Außerdem gilt: Die erkannten Daten dürfen
  nicht vom Stil abhängen. Der Stil ändert nur die Darstellung.

## Vorher / Nachher

Alle 13 Stile haben vorher und nachher dasselbe Ergebnis. Der Stil verändert die Erkennung nicht (Prüfung im Test:
„Fälle, deren erkannte Daten vom Stil abhängen: keine“). Die Tabelle zeigt deshalb einen Stil stellvertretend für alle 13 und die Summe.

| | vorher | nachher |
|---|---|---|
| vollständig korrekt je Stil | 34/52 (65 %) | **52/52 (100 %)** |
| vollständig korrekt gesamt | 442/676 (65 %) | **676/676 (100 %)** |
| Termin ja/nein | 572/676 (85 %) | **676/676 (100 %)** |
| Start | 299/390 (77 %) | **481/481 (100 %)** |
| Titel | 403/442 (91 %) | **533/533 (100 %)** |
| Ort | 117/195 (60 %) | **234/234 (100 %)** |
| Notiz | 0/13 | **13/13** |
| Format des Stils | 234/234 (100 %) | 283/283 (100 %) |
| falsche Termine | 13 (m05 in jedem Stil) | **0** |

Die Nenner unterscheiden sich, weil ein Feld nur dann gezählt wird, wenn ein Eintrag entstanden ist. Vorher fehlten 7 Termine ganz.

| Gruppe (alle Stile) | vorher | nachher |
|---|---|---|
| Einzelnachrichten | 429/520 (83 %) | **520/520** |
| Mehrfach-Nachrichten | 13/156 (8 %) | **156/156** |
| davon Gruppenchats | 0/65 (0 %) | **65/65** |
| Japanisch / Chinesisch | 50 % / 50 % | 100 % / 100 % |
| Russisch / Türkisch | 75 % / 100 % | 100 % / 100 % |

## Behobene Fälle

| Fall | Nachricht(en) | vorher | Ursache und Fix |
|---|---|---|---|
| s06 | „… das Essen am Samstag leider auf Sonntag 19 Uhr verschieben“ | nichts erkannt | Verschiebung mit neuem Datum und Uhrzeit zählt jetzt als Termin. Der alte Tag vor „auf“ wird nicht als Termin gelesen. |
| s07 | „Kino am Fr um 20:15?“ | nichts erkannt | Wochentag-Kürzel nach „am/ab/jeden“ und vor „um“ werden erkannt. |
| s10 | „Morgn um 8 Abfahrt zum Skifahrn, treffpunkt Bhf. Ost“ | nichts erkannt | Tippfehler „morgn“, „Skifahren“ im Wortschatz, „treffpunkt“ ohne Doppelpunkt als Ort. |
| s11 | „Kommt ihr am 24.12. zum Essen? So ab 17 Uhr“ | nichts erkannt | „zum Essen“ als Anlass. |
| s24 | „Sprint planning moved to next Tuesday 10-11am, room Atlas“ | Ort fehlte | „room“/„raum“ auch klein geschrieben als Raum. |
| s31 | „来週の金曜日、19時から忘年会です“ | nichts erkannt | Japanische Feiern (忘年会, 新年会 …) im Wortschatz. |
| s32 | „明天下午3点在星巴克见面吧“ | Ort fehlte | Chinesisch „在…见面“ als Ort. |
| m01 | Treffen Freitag? → lieber 18 Uhr → doch im Café Mondschein | ganztägig, ohne Ort | Spätere kurze Nachricht im selben Chat ergänzt Uhrzeit und Ort des Eintrags. |
| m02, m09, m12 | Ort oder Uhrzeit in einer eigenen Nachricht | ohne Ort/Uhrzeit | wie m01; Russisch „в кафе Пушкин“ als Ort. |
| m03, m08 | „Samstag geht bei mir“ / „Mittwoch nach der Arbeit“, Uhrzeit später | Tag = heute | Der im Gespräch genannte Tag schlägt das geschätzte „heute“. |
| m04, m07 | „ach nee, lieber 20 Uhr“ / „Korrektur: erst um 20 Uhr“ | alte Uhrzeit | Korrektur im selben Chat ändert die Uhrzeit des Eintrags (innerhalb von 3 Stunden). |
| m05 | Mittagessen … → „Sorry, wir müssen das Mittagessen absagen“ | **falscher Termin** | Absage im selben Chat verwirft den noch offenen Vorschlag (Grund „Im Chat abgesagt“). |
| m06 | Retro this week? → Thursday works → Thursday 4pm then, room Atlas | nichts erkannt | „Retro“ im Wortschatz, „then“ beginnt keinen Titel. |
| m08 | Weihnachtsmarkt? → … → 18:30 am Haupteingang | Titel „Haupteingang“ | Das Thema des Gesprächs wird zum Titel, wenn die Regeln nur einen allgemeinen Titel finden. |
| m10 | Kaffee morgen um 10? → im Café Lotte, Hauptstr. 3 | nichts erkannt | „Kaffee“ als Anlass; ein Lokal vor der Adresse bleibt Teil des Orts. |

Außerdem fand der Test für die Paketnachrichten einen echten Fehler. „Paket wurde heute zugestellt“ wurde zum Termin. Das ist
behoben: Ein Zustellstatus ohne angekündigten Tag oder Zeitraum ist kein Termin mehr.

Nach dem Lauf sind noch zwei Darstellungsfehler aufgefallen, die der Test nicht gemessen hat (er prüft Titel über
Stichwörter). Beide sind behoben:
- Titel in den neuen Sprachen hatten Reste der herausgeschnittenen Zeitangaben. Zum Beispiel wurde aus
  „Встреча в в в офисе“ jetzt „Встреча в офисе“, aus „、から忘年会です“ jetzt „忘年会です“ und aus „Saat 'te toplantı var“ jetzt „Toplantı var“.
- Nach einer Änderung von Zeit oder Ort stehen in den Stilen mit Zeit- und Ortszeile („Übersicht“, „Gruppenchat“, „Mit Fälligkeit“) jetzt die neuen Werte oben in der Beschreibung.

Neue Tests dafür: `GespraechNachtraegeTest` (Nachträge, Absage, 3-Stunden-Fenster, Stil-Zeilen) und `TitelNeueSprachenTest`.

## Korrigierte Erwartungen (begründet)

Zwei Erwartungen in den Fällen waren falsch. Sie sind im Feld `begruendung` der Fall-Datei festgehalten. Beide Fälle schlugen
vorher auch mit der korrigierten Erwartung fehl („nichts erkannt“ bzw. falscher Tag, Ort fehlte).

- **m06**: „this week“ + „Thursday“ an einem Donnerstag um 10 Uhr ist heute 16 Uhr, nicht der nächste Donnerstag.
- **m09**: „next Friday“ ist nach der bestehenden App-Regel (`TerminErkennungTest` rel-03/rel-08) der kommende Freitag. Der
  Titel steht in der App-Sprache, „Essen“ für „Dinner“ ist gewollt.

Sonst wurde keine Erwartung an eine Ausgabe angepasst.

## Entscheidung: Paket-Zustellfenster

Entscheidung vom 03.12.2026: Ein angekündigter Zustelltag oder ein Zustellfenster („kommt morgen zwischen 10 und 13 Uhr“) **bleibt ein Termin**.
Der Widerspruch aus dem Test vom 30.11. ist aufgelöst. Der volle und der kurze Prompt für die Modelle sagen jetzt dasselbe
wie die Regeln: angekündigtes Fenster = Termin, Status ohne Fenster („zugestellt“, „unterwegs“) = kein Termin. Abgesichert ist
das durch `ZustellfensterTest`.

## Weitere Prüfungen

| Prüfung | Ergebnis |
|---|---|
| alle Unit-Tests | 446, 0 Fehler |
| `TerminErkennungTest` | 78/78 (unverändert) |
| `Erkennung40Test`, Engine Regeln | 27/40 (unverändert gegenüber 30.11.) |
| Lint | 3 Warnungen (PluralsCandidate ×2, UseKtx). Alle drei gab es schon vorher. |
| Laufzeit je Durchlauf | Ø 3 ms, max 13 ms |

## Grenzen und offene Punkte

- **Nur die Engine *Regeln* ist gemessen.** On-Device-Modell, Cloud und eigener Server sind in diesem Test **nicht getestet**.
  Für diese Engines wurde nur der Prompt an die Zustellfenster-Regel angepasst.
- **Die 50 Fälle wurden in dieser Runde geschrieben und die Fixes danach gezielt darauf gebaut.** 100 % heißt deshalb nur, dass
  diese Fälle gelöst sind. Es heißt nicht, dass die Erkennung allgemein fehlerfrei ist. Ein unabhängiger Maßstab ist der ältere
  40er-Satz: Dort bleiben die Regeln bei 27/40, die Ortsspalte bei 9/17.
- **Absage im Chat:** Verworfen wird nur ein noch offener Vorschlag. Ein Eintrag, der schon im Kalender steht, wird bewusst
  nicht gelöscht.
- **Nachträge** gelten nur im selben Chat, innerhalb von 3 Stunden, für kurze Nachrichten ohne eigenes Datum.
- **Kleinigkeiten im Bestand:** s02 erkennt als Ort „Zahnarztpraxis Dr“, weil der Ort am Punkt von „Dr.“ endet. Titel in
  fremdsprachigen Nachrichten verbinden mit dem Wort der App-Sprache („… mit Олег“). Das ist so gewollt, wirkt aber gemischt.
