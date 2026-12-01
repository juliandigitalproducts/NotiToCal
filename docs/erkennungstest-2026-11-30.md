# Erkennungstest 30.11.2026 – 40 Nachrichten (20 Deutsch, 20 Englisch)

Stand: `main` @ f62615d. Erst gemessen, dann fünf Fixes umgesetzt und neu gemessen (Nachtrag direkt unten).

## Nachtrag: Fixes vom 30.11.2026 (nicht committet)

Fünf der Vorschläge sind umgesetzt (Nr. 1, 3, 4, 5, 6 aus der Tabelle unten). Neue Unit-Tests stehen in
[`ErkennungFixes1130Test.kt`](../app/src/test/java/de/juliandigitalproducts/notitocal/ErkennungFixes1130Test.kt). Alle 355
Unit-Tests sind grün, `TerminErkennungTest` bleibt bei 78/78.

| Fix | Datei | Was |
|---|---|---|
| Absagen | `RuleEngine.kt` (`CANCEL_SOFT`, `CANCEL_HINT`, `isCancellation`) | „have/need to cancel“, „I'm cancelling“, „can't/won't make it“ und „absagen“ zählen als Absage – außer wenn im selben Satz davor ein Hinweis steht („Bei Verhinderung bitte … absagen“, „If you need to cancel, please …“) |
| Erfundene Termine | `Hybrid.kt` | Ort des Modells wird zuerst gegen den Text geprüft; ohne Datum, Uhrzeit oder Zahl im Text und ohne echten Ort wird eine Modell-Antwort ≥ 0,70 verworfen |
| Kurz-Prompt | `Llm.kt` (`Prompt.compact`) | Ortsregel ohne die wörtlichen Beispiele „bei uns“/„laden euch ein“, die kleine Modelle als Ort kopierten |
| US-Datum | `DateParser.kt` (`looksEnglish`) | In englischem Text ohne Jahr wird „12/8“ als Monat/Tag gelesen, wenn das das nähere kommende Datum ist |
| Voller Prompt | `Hybrid.checkModelAnswer`, aufgerufen in `Analyzer.analyze` | Cloud/LAN/Server-Antworten: Absage laut Regeln → kein Termin (außer bei Verschiebung); Datum/Uhrzeit aus dem Parser schlagen die Rechnung des Modells, die Uhrzeit des Modells bleibt, wenn der Parser nur den Tag kennt |
| Ganztägig, Zeitformat | `Llm.kt` (`LlmJson.parse`, `localMinute`) | Reines Datum = immer ganztägig (keine 00:00-Termine mehr); Sekunden und Offsets werden beim Einlesen zu lokaler Zeit `yyyy-MM-ddTHH:mm` |

**Nicht geändert – Paket-Zustellfenster (de-20):** Ein angekündigtes Zustellfenster ist laut bestehender App-Regel absichtlich
ein Termin („zu Hause sein“, `RuleEngine.isDeliveryAnnouncement`, `SecondReview1120Test`, `MessageSamples` Nr. 34). Die
Erwartung im Test ist deshalb auf „Termin 14:00–16:00“ korrigiert (jetzt 31 Termine, 9 Nicht-Termine). Offener Widerspruch:
Der volle Prompt sagt „delivery status → NONE“, gemma4 macht daraus eine Notiz. Wenn Zustellfenster Termine sein sollen,
sollte der Prompt das auch so sagen.

### Vorher / Nachher (gleiche 40 Fälle, de-20 in beiden Spalten mit der korrigierten Erwartung)

| Variante | vollständig korrekt vorher → nachher | Termin ja/nein | falsche Termine | verpasste Termine |
|---|---|---|---|---|
| Regeln (App-Standard) | 24 → **26**/40 (65 %) | 32 → 34 | 1 → **0** | 7 → 6 |
| On-Device Qwen 1.5B, MEDIUM | 26 → **31**/40 (78 %) | 34 → 39 | 2 → **0** | 4 → 1 |
| On-Device Qwen 1.5B, nur Modell | 26 → **32**/40 (80 %) | 33 → 39 | 2 → **0** | 5 → 1 |
| Voller Prompt (gemma4) | 24 → **33**/40 (83 %) | 35 → 38 | 2 → **0** | 3 → 2 |

| Variante (nachher) | Sprache | vollst. korrekt | Termin ja/nein | Start | Titel | Ort |
|---|---|---|---|---|---|---|
| Regeln | de / en | 75 % / 55 % | 85 % / 85 % | 81 % / 80 % | 81 % / 73 % | 75 % / 33 % |
| On-Device MEDIUM | de / en | 90 % / 65 % | 95 % / 100 % | 94 % / 93 % | 94 % / 93 % | 88 % / 44 % |
| On-Device nur Modell | de / en | 90 % / 70 % | 95 % / 100 % | 94 % / 93 % | 88 % / 87 % | 100 % / 67 % |
| Voller Prompt (gemma4) | de / en | 85 % / 80 % | 95 % / 95 % | 94 % / 87 % | 94 % / 93 % | 75 % / 67 % |

Vorsicht beim On-Device-Sprung: Die geänderte Ortsregel ändert den Prompt-Text. Damit ziehen auch die gesampelten
Antworten (Temperatur 0,8) anders, und ein Teil der Verbesserung kann Zufall sein (z. B. de-07 wird jetzt erkannt).
Belastbar sind die gezielt behobenen Fälle: de-03, de-19, en-04, en-05, en-13, en-15, en-16, en-19 und die 00:00-Termine.

### Verbleibende Fehler (nachher)

| id | Nachricht | Regeln | On-Device MEDIUM | On-Device nur Modell | voller Prompt (gemma4) |
|---|---|---|---|---|---|
| de-04 | nächsten freitag 19:30 bowling? 🎳 | ❌ FN (EVENT/BELOW_MIN) | ✅ | ✅ | ✅ |
| de-05 | Erinnerung: übermorgen ist Betriebsausflug nach Bamberg (ganztägig) | ❌ Ort 'null' statt ~Bamberg | ✅ | ✅ | ❌ Ort 'null' statt ~Bamberg |
| de-07 | kömmst du am samstag zum gebutstag von lena? fängt um 4 an bei ihr | ❌ FN (EVENT/BELOW_MIN) | ✅ | ✅ | ✅ |
| de-08 | Skifreizeit vom 28.12. bis 2.1. in Saalbach – bitte bis Freitag anmeld… | ✅ | ✅ | ✅ | ❌ Ort 'null' statt ~Saalbach |
| de-10 | Morgen früh um 7 hol ich dich ab, dann fahren wir zum Flughafen | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (EVENT/BELOW_MIN) | ✅ |
| de-15 | Heiligabend um 18 Uhr Essen bei Oma in Würzburg 🎄 | ❌ Ort 'Oma' statt ~Würzburg | ❌ Ort 'Oma' statt ~Würzburg | ❌ Titel | ✅ |
| de-20 | Ihr DHL Paket kommt heute zwischen 14:00 und 16:00 Uhr. | ✅ | ✅ | ✅ | ❌ FN (NOTE/NOTE) |
| en-01 | Are you free tomorrow at 3pm? Thinking coffee at Blue Bottle | ❌ Titel | ❌ Titel | ❌ Titel | ✅ |
| en-02 | Let's do lunch next Friday at 12:30 at Nando's on High Street | ✅ | ✅ | ❌ Ort 'High Street' statt ~Nando | ✅ |
| en-03 | Invitation: Design Review @ Thu Dec 10, 2026 2pm - 3pm (CET) ⏎ Where: … | ❌ Ort 'Thu Dec 10' statt ~Room B | ❌ Ort 'Thu Dec 10' statt ~Room B | ✅ | ✅ |
| en-04 | Reminder: Your dental cleaning with Dr. Patel is on 12/8 at 9:15 AM. R… | ❌ FN (TASK/BELOW_MIN) | ✅ | ✅ | ✅ |
| en-06 | Conference in Lisbon Dec 14-16, hotel is booked | ✅ | ✅ | ✅ | ❌ FN (NOTE/NOTE) |
| en-07 | dinnr at moms on sunday 6ish? | ❌ FN (NONE/NOTHING) | ❌ Start 2026-12-06T00:00 statt 2026-12-06T18:00; ganztägig true | ❌ Start 2026-12-06T00:00 statt 2026-12-06T18:00; ganztägig true | ❌ Start 2026-12-06T00:00 statt 2026-12-06T18:00; ganztägig true |
| en-10 | Don't forget, Saturday is Emma's birthday party at the trampoline park… | ❌ Ort 'null' statt ~trampoline | ❌ Ort 'null' statt ~trampoline | ✅ | ❌ Ort 'Trampolinpark' statt ~trampoline |
| en-11 | Hi Julian, your interview with Acme Corp is scheduled for Monday, Dece… | ❌ Ort 'null' statt ~Baker | ❌ Ort 'null' statt ~Baker | ✅ | ✅ |
| en-12 | Movie tonight at 8? 🍿 Cinema City | ❌ FN (EVENT/BELOW_MIN) | ✅ | ✅ | ✅ |
| en-13 | Follow-up appointment in two weeks, same time (10:30) | ✅ | ✅ | ❌ Titel | ✅ |
| en-14 | Flight LH 401 departs Dec 19 at 17:55 from FRA | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA |
| en-15 | Yoga every Tuesday at 7pm starting this week at the community center | ❌ Ort 'null' statt ~community | ❌ Ort 'null' statt ~community | ❌ Ort 'null' statt ~community | ✅ |

Noch offen sind die Vorschläge 2 (entfällt, siehe oben), 7 („6ish“ und Modell-Uhrzeit im On-Device-Merge), 8 (kurze
Chat-Verabredungen in den Regeln), 9/10 (Titel und Orte der Regeln), 11 (Titelsprache im Kurz-Prompt) und 12 („nächsten Freitag“).

Alles unterhalb dieses Nachtrags ist der Stand **vor** den Fixes.

## Nachtrag 2: Termine über mehrere Chat-Nachrichten (30.11.2026, nicht committet)

Geprüft mit dem Gruppenchat „Kino?“ – „ja“ – „Marktplatz“ – „14 Uhr“ – „der 4te“. Vorher entstand daraus kein Termin. Jetzt
entsteht der Vorschlag **„Kino mit Person2 und Person3“, 4.12.2026 14:00–17:00, Ort Marktplatz** (danach Kino-Suche dort).
Tests: [`KonversationGruppeTest`](../app/src/test/java/de/juliandigitalproducts/notitocal/KonversationGruppeTest.kt) und
[`KonversationPipelineTest`](../app/src/test/java/de/juliandigitalproducts/notitocal/KonversationPipelineTest.kt) (durch die ganze Pipeline).

| Problem vorher | jetzt | Datei |
|---|---|---|
| Kurze Antworten („ja“, „14 Uhr“, „der 4te“ < 8 Zeichen) wurden vor der Zusammenführung als „zu kurz“ verworfen | gehen in den Gesprächsfaden; schließen sie einen Termin ab, wird die Nachricht doch verarbeitet | `Pipeline.kt` |
| ein Faden je Person („Person2 @ Gruppe“) | ein Faden je Chat: Direktchat oder ganze Gruppe; Verlauf nach Neustart gruppenweit (`LogRepository.chatSince`) | `ConversationAggregator.kt`, `Stores.kt` |
| Fenster fest 3 Stunden | 14 Tage; Verlauf liefert die neuesten 300 statt der ältesten 50 Nachrichten | `ConversationAggregator.kt`, `Stores.kt` |
| – | **Zusammenhang statt bloßem Zeitfenster** (`ConversationAggregator.coherentChain`): Innerhalb von 3 h gehört eine Nachricht zum Gespräch („Kino?“ – „ja“), solange seit der letzten Nachricht zum Plan höchstens **10** andere kamen. Nach längerer Pause geht der Plan nur mit einer Nachricht weiter, die davon handelt (Thema, Tag, Uhrzeit, Platz/Adresse, „wann/treffen/Termin“); anderes bleibt draußen – „wann treffen wir uns?“ (1.1.) … „wie alt ist dein Handy?“ (4.1.) – „6“ gehört zum Handy. Nach **mehr als 10** anderen Nachrichten ruht der Plan: Er kommt innerhalb der 14 Tage nur mit einer passenden Frage („wann gehen wir ins Kino?“) und einer unmittelbar folgenden Antwort zurück; eine andere Plan-Nachricht beginnt einen neuen Plan | `ConversationAggregator.kt` |
| – | **Unsicher → lokale KI:** Wird nach einer Pause nur schwach angeknüpft (kein gleiches Thema, kein genannter Tag) oder nach mehr als 10 Nachrichten zurückgeholt, fragt die App das On-Device-Modell, ob alles derselbe Plan ist (ja/nein, bleibt auf dem Gerät). „Nein“ verhindert den Vorschlag; ohne Modell bleibt es ein Vorschlag mit dem Hinweis „unsure“ | `ConversationAggregator.kt`, `Pipeline.kt` |
| „ja“ war keine Zusage, ohne „ok“ nie ein Vorschlag | „ja“, „bin dabei“, „yes“ … zählen; Tag + Uhrzeit + Thema reichen auch ohne Zusage | `ConversationAggregator.kt` |
| letzte Nachricht mit schwachem Eigen-Ergebnis („der 4te“) verhinderte den Vorschlag | Faden gewinnt, wenn die Nachricht allein ignoriert würde | `Pipeline.kt` |
| „14 Uhr“ allein bekam ein geschätztes Datum und hätte einen falschen Vorschlag ausgelöst | geschätzter Tag zählt nur, wenn nie ein Tag genannt wird, und reicht nie für einen Vorschlag | `ConversationAggregator.kt` |
| „der 4te“ nicht erkannt; der 4. galt am 4. auch nach der Uhrzeit | „der 4te/der 4.“ erkannt; am 4.12. ab 14:01 (Termin 14 Uhr) ist es der 4.1.2027 – auch wenn die Uhrzeit aus einer anderen Nachricht kommt | `DateParser.kt`, `ConversationAggregator.kt` |
| erste Uhrzeit blieb für immer | neueste Uhrzeit gilt („lieber 15 Uhr“), Endangaben („bis 22 Uhr zu Ende“) nicht | `ConversationAggregator.kt` |
| kein Kontextabbruch | nach einem Termin/Vorschlag aus dem Chat wird der Faden geschlossen, auch nach Neustart (Verlauf beginnt nach dem letzten Termin des Chats) | `ConversationAggregator.kt`, `Pipeline.kt` |
| Titel ohne Teilnehmer | „Kino mit Anna“, „… mit Anna, Ben und Cem“; mehr als 3 Personen: „Kino mit <Gruppenname>“ (nur mit „Absender im Titel“, Standard an) | `ConversationAggregator.kt`, `Pipeline.kt` |
| Kino nur gesucht, wenn seine *Adresse* am Marktplatz liegt; Ortssuche sah nur die letzte Nachricht | Marktplatz nahe Wohnort wird geortet, Kinos im Umkreis von 1,5 km gewertet: `2·ln(1+Besuche) − Abstand zum Platz/500 m − Abstand zur Wohnung/10 km`; Ortssuche mit dem ganzen Gesprächsverlauf | `PlaceRecall.kt`, `PlaceOnline.kt`, `LocationEnricher.kt` |

Grenzen: Eigene Nachrichten erzeugen keine Benachrichtigung – schreibt nur man selbst „Kino“, heißt der Termin „Treffen mit …“
und die Kino-Suche entfällt. Kurze Antworten werden nicht gespeichert; sie halten im Faden, solange der Dienst läuft (der
Benachrichtigungsdienst wird von Android selten beendet). Die Kino-Suche um den Platz braucht Netz und ist ohne Gerät nicht
getestet (nur die Gewichtung).

## Kurzfassung

| Variante | vollständig korrekt | Termin ja/nein richtig | falsche Termine (FP) | verpasste Termine (FN) | Ø Zeit je Nachricht* |
|---|---|---|---|---|---|
| **Regeln** (App-Standard) | 23/40 (58 %) | 31/40 (78 %) | 2 | 7 | < 1 ms |
| **On-Device Qwen 2.5 1.5B**, Modus MEDIUM (Standardmodus) | 25/40 (63 %) | 33/40 (83 %) | 3 | 4 | 163 ms |
| **On-Device Qwen 2.5 1.5B**, jede Nachricht ans Modell (THOROUGH) | 25/40 (63 %) | 32/40 (80 %) | 3 | 5 | 496 ms |
| **Voller App-Prompt** (Cloud/LAN/Server-Weg), Beispielmodell gemma4 | 25/40 (63 %) | 36/40 (90 %) | 2 | 2 | 2,6 s |

\* Auf einem MacBook Pro M1 Max mit warmem Modell in Ollama. Das ist **nicht** die Zeit am Handy: MediaPipe auf einem
Mittelklasse-Gerät ist deutlich langsamer, und der erste Aufruf mit Modell-Laden dauerte hier allein 7,9 s.

**Bewertung:**

- Keine Variante ist verlässlich genug, um Termine ungefragt einzutragen. Gut ist, dass die App das mit den
  Standard-Einstellungen auch nicht tut: Termine werden nur **vorgeschlagen** (Modus „Nachfragen“, kein einziges AUTO).
  Die 2–3 falschen Termine je Variante landen also als Vorschlag beim Nutzer und nicht direkt im Kalender.
- Die **Regeln** (App-Standard) erkennen die Termine selbst ordentlich, aber Titel und Orte sind schwach (ganze Sätze als
  Titel, Ort nur bei 9 von 17). Wenn sie einen Termin finden, stimmen Datum und Uhrzeit fast immer. Sie verpassen vor allem kurze
  Chat-Nachrichten ohne Schlüsselwort („nächsten freitag 19:30 bowling?“, „Movie tonight at 8?“).
- Das **On-Device-Modell** bringt wenig: +2 vollständig korrekte Fälle, dafür **ein falscher Termin mehr**.
  Den erfindet das Modell aus reinem Smalltalk („lol that was hilarious 😂 see you around“ → „Meeting with friend“ am 4.12. um 14:00).
  Die Titel sind kürzer und besser, aber bei englischen Nachrichten oft sinnlos übersetzt („Stundenrausveranstaltung“ für „Standup“).
- Mit dem **vollen Prompt** erkennt ein größeres Modell am zuverlässigsten, *ob* es ein Termin ist (90 %), und schreibt
  die besten Titel (93 %). Beim *Wann* verrechnet es sich aber öfter als die Regeln (Start 70 %). Auf diesem Weg prüfen die
  Regeln das Datum nicht nach.
- **Deutsch ist durchweg besser als Englisch** (z. B. On-Device 80 % gegenüber 45 % vollständig korrekt). Die Hauptgründe auf
  Englisch: Orte nach „at …“/„from …“, US-Datum „12/8“, „cancel“ ohne „-ed“ und übersetzte Titel.
- Gut erkannt werden in allen Varianten: Dauern („dauert 90 Minuten“, „for 30 minutes“, alle Enden 7/7 bei Regeln und
  On-Device), Zeitzonen-Kürzel EST/PST (Regeln), mehrtägige Zeiträume, Verschiebungen, Feiertage, Einmalcodes, Rückblicke.

## Aufbau

### Wie die App aus einer Nachricht einen Termin macht (gemessener Weg)

1. `Pipeline.process`: Erkennungsmodus **MEDIUM** (Standard). `RuleEngine.analyze` läuft zuerst. Ist das Ergebnis kein
   NONE und die Sicherheit ≥ 0,75, gilt es. Sonst ruft die Pipeline `Analyzer.analyze` auf.
2. `Analyzer.analyze`: eigener bzw. Debug-Text wird verworfen. Bei Engine „Regeln“ entscheiden nur die Regeln. Bei
   Modell-Engines kommt zuerst der Vorfilter (`RuleEngine.relevance` < 0,2 → kein Modellaufruf).
   - **On-Device:** Kurz-Prompt `Prompt.compact` (Few-Shot, Felder date/time) mit Prefill `{"kind":"`, Qwen-Chat-Template
     (`OnDeviceLlm.format`), MediaPipe. Danach `LlmJson.parse`, dann `Hybrid.merge`: Art vom Modell (mit Schutzregeln),
     **Datum, Uhrzeit und Ende aus dem `DateParser`**, Ort nur, wenn er im Text vorkommt. Zum Schluss `RuleEngine.sanitizeDetection`.
   - **Cloud / LAN / eigener Server:** voller Prompt `Prompt.system` + `Prompt.user`, danach `LlmJson.parse` →
     `sanitizeDetection`. **Datum und Uhrzeit übernimmt die App ungeprüft vom Modell.**
3. `StyleTemplates.applyToRuleEntry` (Vorlage nur für Regel-Einträge) → `Analyzer.decide`: Schwelle 0,6, Vergangenheit,
   „zu weit weg“, Standarddauer 60 min, Modus „Nachfragen“.
4. Kalender (`output/Targets.kt`): `Detection.startDateTime()` macht aus Sekunden und Offsets („…T10:00:00-05:00“) die
   Gerätezeit. Ganztägig wird als UTC-Mitternacht geschrieben, sonst in `ZoneId.systemDefault()`.

### Testharness

- Test: [`Erkennung40Test.kt`](../app/src/test/java/de/juliandigitalproducts/notitocal/Erkennung40Test.kt)
- Fälle mit Erwartung: [`erkennung40/faelle.json`](../app/src/test/resources/erkennung40/faelle.json)
  (Quelle, Merkmal, Text, erwarteter Start/Ende/ganztägig/Titelwörter/Ort)
- Festes „jetzt“: **Mo 30.11.2026 09:15 Europe/Berlin**, Nutzersprache Deutsch (wie ein deutsches Gerät).
- Der Test ruft die echten Klassen der App auf: `RuleEngine`, `Analyzer.prefilterRelevance`, `Prompt`, `LlmJson`,
  `Pseudonymizer`, `Hybrid`, `StyleTemplates`, `Privacy`, `Analyzer.decide`, `CloudLlmClient`, `Http`. Die Verzweigung aus `Pipeline`
  und `Analyzer.analyze` ist im Test Zeile für Zeile nachgebaut, weil `Analyzer` den On-Device-Aufruf fest verdrahtet hat
  und `Pipeline` einen echten App-Kontext braucht. **Nicht** enthalten: Benachrichtigungsfilter, Zusammenführen mehrerer
  Nachrichten, Online-Ortssuche, Duplikatprüfung und das eigentliche Schreiben in den Kalender.
- **Modell beim On-Device-Weg:** MediaPipe läuft nur auf Android. Deshalb erzeugt Ollama die Antwort mit demselben
  Grundmodell wie die empfohlene App-Datei (Qwen 2.5 1.5B Instruct). Unterschied: GGUF Q4_K_M statt `.task` q8. Gleich sind
  der Prompt-Text (Template per Reflection aus `OnDeviceLlm`), das Prefill, der Kontext (1268 Token) und die
  MediaPipe-Sampling-Standardwerte aus `tasks-genai` 0.10.35 (topK 40, topP 1, Temperatur 0,8, Seed 0). Zwei Läufe
  ergaben dieselben Zahlen.
- **Voller Prompt:** der echte `CloudLlmClient` mit Provider Ollama (wie „Ollama (LAN)“ in der App und wie der eigene
  Server im Ollama-Modus). Das Modell **gemma4** ist ein Beispiel, kein App-Standard. Mit einem Cloud-Modell sind
  andere Werte zu erwarten.
- Ausführen:
  - Regeln (immer, ohne Netz): `./gradlew --offline :app:testDebugUnitTest --tests '*Erkennung40Test.regeln'`
  - mit Modellen (Ollama mit `qwen2.5:1.5b-instruct` und `gemma4:latest` nötig, sonst übersprungen):
    `NOTITOCAL_ERKENNUNG_LLM=1 ./gradlew --offline :app:testDebugUnitTest --tests '*Erkennung40Test*'`
  - Andere Modelle: `NOTITOCAL_ONDEVICE_MODELL=…`, `NOTITOCAL_VOLL_MODELL=…`
  - Ergebnis: `app/build/reports/erkennung40-<variante>.md` (Tabelle) und `.json` (inkl. Rohantwort und Modellzeit)
- Der Test misst nur. Rot wird er nur bei kaputten Testdaten (40 Fälle, 20/20, 9 Negativfälle).

### Bewertungsregeln

- „Termin erkannt“ = Art EVENT **und** `decide` nicht IGNORE (also ein Vorschlag oder Eintrag im Kalender). Eine Aufgabe
  oder Notiz zählt als „kein Termin“.
- Start/Ende werden so verglichen, wie die App sie in den Kalender schreibt (`startDateTime()` auf Minuten, bei ganztägig
  nur das Datum). Das Ende wird nur geprüft, wenn die Nachricht ein Ende oder eine Dauer nennt.
- Titel: Eines der erwarteten Wörter muss vorkommen (deutsch oder englisch). Das ist streng: Ein paar sinnvolle Titel zählen
  als falsch („Treffen am Blue Bottle“, „Date Night at Cinema City“, „Folgebesprechung“).
- Ort: Der erwartete Teil muss im Ort stehen. „Trampolinpark“ für „trampoline park“ zählt als falsch.
- Feldquoten (Start, ganztägig, Titel) beziehen sich auf alle 30 Termine. Ein verpasster Termin zählt dort als falsch.
- Mehrdeutig: „nächsten Freitag“ / „next Friday“ an einem Montag. Erwartet ist der 4.12. (so steht es in den
  `DATE_RULES` der App). Der volle Prompt mit gemma4 nimmt den 11.12. – das ist sprachlich vertretbar, widerspricht aber der App-Regel.

## Ergebnisse je Sprache und Feld

| Variante | Sprache | vollst. korrekt | Termin ja/nein | Start | Ende (7) | ganztägig | Titel | Ort (17) | FP | FN |
|---|---|---|---|---|---|---|---|---|---|---|
| Regeln | de | 13/20 (65 %) | 15/20 (75 %) | 11/15 | 4/4 | 11/15 | 11/15 | 6/8 | 1 | 4 |
| Regeln | en | 10/20 (50 %) | 16/20 (80 %) | 12/15 | 3/3 | 12/15 | 11/15 | 3/9 | 1 | 3 |
| On-Device MEDIUM | de | 16/20 (80 %) | 17/20 (85 %) | 13/15 | 4/4 | 13/15 | 13/15 | 7/8 | 1 | 2 |
| On-Device MEDIUM | en | 9/20 (45 %) | 16/20 (80 %) | 13/15 | 3/3 | 13/15 | 11/15 | 4/9 | 2 | 2 |
| On-Device nur Modell | de | 16/20 (80 %) | 17/20 (85 %) | 13/15 | 4/4 | 13/15 | 13/15 | 7/8 | 1 | 2 |
| On-Device nur Modell | en | 9/20 (45 %) | 15/20 (75 %) | 12/15 | 3/3 | 12/15 | 8/15 | 6/9 | 2 | 3 |
| Voller Prompt (gemma4) | de | 14/20 (70 %) | 18/20 (90 %) | 12/15 | 4/4 | 14/15 | 14/15 | 5/8 | 1 | 1 |
| Voller Prompt (gemma4) | en | 11/20 (55 %) | 18/20 (90 %) | 9/15 | 2/3 | 14/15 | 14/15 | 6/9 | 1 | 1 |

Im Modus MEDIUM entschieden die Regeln 23 der 40 Nachrichten allein (Sicherheit ≥ 0,75). 4 hielt der Vorfilter zurück, nur 13
gingen ans Modell. Die Laufzeit des Modellaufrufs (warm, M1 Max): Qwen 1.5B Ø 545 ms (max. 877 ms), gemma4 Ø 2,9 s (max. 3,9 s).

## Alle Fälle

FN = Termin verpasst, FP = falscher Termin (als Vorschlag).

| id | Quelle | Merkmal | Nachricht | erwartet | Regeln | On-Device MEDIUM | On-Device nur Modell | voller Prompt (gemma4) |
|---|---|---|---|---|---|---|---|---|
| de-01 | WhatsApp | relativ (morgen), Ort | Hey, hast du morgen um 15 Uhr Zeit für nen Kaffee im Café Lotte? | 2026-12-01T15:00 | ✅ | ✅ | ✅ | ✅ |
| de-02 | E-Mail | absolut, Zeitraum, Raum | Betreff: Einladung Projekt-Kickoff ⏎ Hallo zusammen, der Kickoff findet am Donnerstag, 1… | 2026-12-10T10:00–11:30 | ✅ | ✅ | ✅ | ✅ |
| de-03 | SMS | absolut ohne Jahr, Praxis | Praxis Dr. Albers: Ihr Termin am 07.12. um 08:40 Uhr ist bestätigt. Bei Verhinderung bit… | 2026-12-07T08:40 | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (NONE/NOTHING) | ❌ FN (NONE/NOTHING) | ✅ |
| de-04 | WhatsApp | nächsten Freitag, Kleinschrift, Emoji | nächsten freitag 19:30 bowling? 🎳 | 2026-12-04T19:30 | ❌ FN (EVENT/BELOW_MIN) | ✅ | ✅ | ❌ Start 2026-12-11T19:30 (mehrdeutig) |
| de-05 | Signal | ganztägig, übermorgen, Ort | Erinnerung: übermorgen ist Betriebsausflug nach Bamberg (ganztägig) | 2026-12-02 | ❌ Ort 'null' statt ~Bamberg | ✅ | ✅ | ❌ Ort 'null' statt ~Bamberg |
| de-06 | Kalender-Einladung (Outlook) | Einladung, Zeitraum, Zeitzone MEZ, Online-Ort | Einladung: Quartalsreview ⏎ Wann: Mi., 16. Dezember 2026 14:00–15:30 (MEZ) ⏎ Wo: Microsof… | 2026-12-16T14:00–15:30 | ✅ | ✅ | ✅ | ✅ |
| de-07 | WhatsApp | Tippfehler, "um 4" = nachmittags | kömmst du am samstag zum gebutstag von lena? fängt um 4 an bei ihr | 2026-12-05T16:00 | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (EVENT/BELOW_MIN) | ❌ Start 2026-12-05T00:00 statt 2026-12-05T16:00 |
| de-08 | E-Mail Verein | mehrtägig über Jahreswechsel, Ort | Skifreizeit vom 28.12. bis 2.1. in Saalbach – bitte bis Freitag anmelden! | 2026-12-28 bis 2027-01-02 | ✅ | ✅ | ✅ | ❌ Ort 'null' statt ~Saalbach |
| de-09 | Slack | Zeitzone EST → MEZ (+6 h) | Call mit dem Team in New York am Mittwoch um 10:00 EST | 2026-12-02T16:00 | ✅ | ✅ | ✅ | ✅ |
| de-10 | Telegram | morgen früh um 7 | Morgen früh um 7 hol ich dich ab, dann fahren wir zum Flughafen | 2026-12-01T07:00 | ❌ FN (EVENT/BELOW_MIN) | ✅ | ✅ | ✅ |
| de-11 | E-Mail Schule | absolut mit Wochentag, Ort | Liebe Eltern, der Elternabend der Klasse 4b findet am Dienstag, 8. Dezember, um 19:00 Uh… | 2026-12-08T19:00 | ✅ | ✅ | ❌ Ort 'Grundschule' statt ~Aula | ✅ |
| de-12 | WhatsApp Gruppe | heute, "halb 8" abends | Heute um halb 8 Probe im Gemeindesaal, bitte pünktlich sein | 2026-11-30T19:30 | ✅ | ✅ | ✅ | ❌ FN (EVENT/PAST): 07:30 angenommen |
| de-13 | E-Mail | Verschiebung (nur neuer Termin zählt) | Kleine Änderung: Das Teammeeting wird von Donnerstag auf Freitag 9 Uhr verschoben. | 2026-12-04T09:00 | ✅ | ✅ | ✅ | ✅ |
| de-14 | SMS | Dauer in Minuten | Massage am 12.12. um 11 Uhr, dauert 90 Minuten | 2026-12-12T11:00–12:30 | ✅ | ✅ | ✅ | ✅ |
| de-15 | WhatsApp Familie | Feiertag (Heiligabend), Ort | Heiligabend um 18 Uhr Essen bei Oma in Würzburg 🎄 | 2026-12-24T18:00 | ❌ Ort 'Oma' statt ~Würzburg | ❌ Ort 'Oma' statt ~Würzburg | ✅ | ✅ |
| de-16 | WhatsApp | NEGATIV: Rückblick/Smalltalk | Danke nochmal für gestern, war ein super Abend! 😊 | kein Termin | ✅ | ✅ | ✅ | ✅ |
| de-17 | SMS | NEGATIV: Einmalcode | Ihr Bestätigungscode lautet 482913. Er ist 10 Minuten gültig. | kein Termin | ✅ | ✅ | ✅ | ✅ |
| de-18 | Newsletter | NEGATIV: Werbung mit Frist | Nur bis Sonntag: 20 % auf alle Wintermäntel! Jetzt im Shop sichern. | kein Termin | ✅ | ✅ | ✅ | ✅ |
| de-19 | WhatsApp Verein | NEGATIV: Absage mit Datum/Uhrzeit | Das Training morgen um 18 Uhr fällt leider aus, Halle ist gesperrt. | kein Termin | ✅ | ✅ | ✅ | ❌ FP 2026-12-01 („Training“) |
| de-20 | DHL-App | NEGATIV: Paketstatus mit Zeitfenster | Ihr DHL Paket kommt heute zwischen 14:00 und 16:00 Uhr. | kein Termin | ❌ FP 2026-11-30T14:00 | ❌ FP 2026-11-30T14:00 | ❌ FP 2026-11-30T14:00 | ✅ |
| en-01 | WhatsApp | relative (tomorrow), place | Are you free tomorrow at 3pm? Thinking coffee at Blue Bottle | 2026-12-01T15:00 | ❌ Titel „Are you free“ | ❌ Titel „Are you free“ | ❌ Titel „Treffen am Blue Bottle“ (vertretbar) | ✅ |
| en-02 | iMessage | next Friday, place | Let's do lunch next Friday at 12:30 at Nando's on High Street | 2026-12-04T12:30 | ✅ | ✅ | ✅ | ❌ Start 2026-12-11T12:30 (mehrdeutig) |
| en-03 | Calendar invite (Google) | invite, range, CET | Invitation: Design Review @ Thu Dec 10, 2026 2pm - 3pm (CET) ⏎ Where: Conference Room B ⏎… | 2026-12-10T14:00–15:00 | ❌ Ort 'Thu Dec 10' statt ~Room B | ❌ Ort 'Thu Dec 10' statt ~Room B | ✅ | ✅ |
| en-04 | SMS | US date 12/8, AM | Reminder: Your dental cleaning with Dr. Patel is on 12/8 at 9:15 AM. Reply C to confirm. | 2026-12-08T09:15 | ❌ FN (TASK/BELOW_MIN) | ❌ FN: Start 2027-08-12 (BELOW_MIN) | ❌ FN: Start 2027-08-12 (BELOW_MIN) | ✅ |
| en-05 | E-Mail | time zone PST → CET (+9 h), meeting link | Webinar starts Wednesday 11am PST – link: https://zoom.us/j/123456789 | 2026-12-02T20:00 | ✅ | ✅ | ✅ | ❌ Start 2026-12-02T11:00 (PST ignoriert) |
| en-06 | Slack | multi-day range, place | Conference in Lisbon Dec 14-16, hotel is booked | 2026-12-14 bis 2026-12-16 | ✅ | ✅ | ❌ Ort 'Hotel City Center' (erfunden) | ❌ FN (NOTE) |
| en-07 | WhatsApp | typo, "6ish" = evening | dinnr at moms on sunday 6ish? | 2026-12-06T18:00 | ❌ FN (NONE/NOTHING) | ❌ FN (EVENT/BELOW_MIN) | ❌ FN (EVENT/BELOW_MIN) | ❌ Start 2026-12-06T00:00 statt 18:00 |
| en-08 | Slack | moved, tomorrow | Standup moved to 9:45 tomorrow, same room | 2026-12-01T09:45 | ✅ | ✅ | ❌ Titel „Stundenrausveranstaltung“ | ✅ |
| en-09 | Teams chat | duration 30 minutes | Can we hop on a call Thursday at 4pm for 30 minutes? | 2026-12-03T16:00–16:30 | ✅ | ✅ | ✅ | ✅ |
| en-10 | WhatsApp | all-day (no time), place | Don't forget, Saturday is Emma's birthday party at the trampoline park! | 2026-12-05 | ❌ Ort 'null' | ❌ Ort 'null' | ✅ | ❌ Ort 'Trampolinpark' (übersetzt) |
| en-11 | E-Mail recruiter | greeting with name, full address | Hi Julian, your interview with Acme Corp is scheduled for Monday, December 14 at 10:00 AM… | 2026-12-14T10:00 | ❌ Ort 'null' statt ~Baker | ❌ Ort 'null' statt ~Baker | ✅ | ✅ |
| en-12 | Messenger | tonight, bare hour 8 | Movie tonight at 8? 🍿 Cinema City | 2026-11-30T20:00 | ❌ FN (EVENT/BELOW_MIN) | ❌ Titel „Date Night at Cinema City“ | ❌ Titel „Date Night at Cinema City“ | ✅ |
| en-13 | SMS clinic | in two weeks | Follow-up appointment in two weeks, same time (10:30) | 2026-12-14T10:30 | ✅ | ✅ | ❌ Titel „Folgebesprechung“ (vertretbar) | ❌ Start 2026-12-10T10:30 statt 12-14 |
| en-14 | Airline app | 24 h time, airport code | Flight LH 401 departs Dec 19 at 17:55 from FRA | 2026-12-19T17:55 | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA | ❌ Ort 'null' statt ~FRA |
| en-15 | E-Mail | recurring (first occurrence), place | Yoga every Tuesday at 7pm starting this week at the community center | 2026-12-01T19:00 | ❌ Ort 'null' statt ~community | ❌ Ort 'null' statt ~community | ❌ FN (TASK) | ❌ Start 2026-11-30T19:00 (Montag statt Dienstag) |
| en-16 | WhatsApp | NEGATIVE: small talk | lol that was hilarious 😂 see you around | kein Termin | ✅ | ❌ FP 2026-12-04T14:00 „Meeting with friend“ | ❌ FP 2026-12-04T14:00 „Meeting with friend“ | ✅ |
| en-17 | SMS | NEGATIVE: one-time code | Your verification code is 739201. Do not share it with anyone. | kein Termin | ✅ | ✅ | ✅ | ✅ |
| en-18 | Newsletter | NEGATIVE: ad with deadline | Black Friday deals end tonight at midnight – up to 50% off! | kein Termin | ✅ | ✅ | ✅ | ✅ |
| en-19 | E-Mail | NEGATIVE: cancellation with date/time | Sorry, I have to cancel our meeting on Wednesday at 2pm. Will get back to you. | kein Termin | ❌ FP 2026-12-02T14:00 | ❌ FP 2026-12-02T14:00 | ❌ FP 2026-12-02T14:00 | ❌ FP 2026-12-02T14:00 |
| en-20 | E-Mail | NEGATIVE: look-back | Thanks for coming to the workshop last Thursday, slides attached. | kein Termin | ✅ | ✅ | ✅ | ✅ |

## Befunde mit Ursache

Nach Wirkung geordnet. Die Zeilen- und Funktionsangaben beziehen sich auf den Stand f62615d.

### A. Falsche Termine (FP)

1. **Englisches „cancel“ wird nicht als Absage erkannt.** Das betrifft alle Varianten (en-19). Die Regex `CANCEL` in
   `RuleEngine.kt` (Z. 107–110) kennt nur `cancelled|canceled|called off`, aber nicht „cancel our meeting“, „have to cancel“,
   „can't make it“ oder „need to reschedule“. Die Regeln selbst und `Hybrid.merge` (`signals.cancelled`) greifen deshalb
   nicht. Auch gemma4 schreibt „muss abgesagt werden“ in die Beschreibung und antwortet trotzdem EVENT.
2. **Erfundener Termin aus Smalltalk umgeht die Hybrid-Schutzregel** (en-16, On-Device). Qwen antwortet mit
   `"location":"bei uns"`. Das ist wörtlich aus dem Kurz-Prompt kopiert („if "bei uns"/"laden euch ein" is used …“), dazu
   Konfidenz 0,95. Die Schutzregel in `Hybrid.merge` (Z. 69) setzt nur auf NONE, wenn `llm.confidence < 0.70` **und**
   `llm.location.isNullOrBlank()`. Beides scheitert: 0,95 ist nicht < 0,70, und der Ort ist gesetzt. Dass „bei uns“ gar nicht
   im Text steht, prüft die App erst *danach* (Ortsprüfung weiter unten). Das Datum 4.12. 14:00 kommt allein vom Modell, denn der
   `DateParser` fand nichts.
3. **Paket-Zustellfenster wird zum Termin** (de-20: Regeln und On-Device). *Nachtrag: Das ist eine bewusste App-Regel, kein Fehler – siehe oben.* „Ihr DHL Paket kommt heute zwischen 14:00 und
   16:00“ bekommt Sicherheit 0,85. Der Prompt nennt „delivery status“ als NONE, die Regeln haben aber keine Rausch-Wörter
   für Paket/Zustellung/Sendung/„kommt heute“.
4. **Voller Prompt: Absage wird zum ganztägigen „Training“** (de-19, gemma4). Auf dem Cloud/Server-Weg prüft
   `sanitizeDetection` keine Absage-Signale. Die Regeln wüssten es hier (`fällt … aus` wird erkannt), werden aber nicht gefragt.

### B. Verpasste Termine (FN)

5. **„Bitte … absagen“ in einer Terminbestätigung gilt als Absage** (de-03, Regeln und On-Device). Die `CANCEL`-Regex
   enthält `absagen`. „Bei Verhinderung bitte 24 h vorher absagen“ steht in fast jeder Praxis-SMS. Folge: Die Regeln ziehen
   0,5 Punkte ab (Sicherheit 0,42 → ignoriert), und `Hybrid.merge` setzt die *richtige* Modellantwort (EVENT, 0,95) auf NONE.
   Das ist einer der häufigsten echten Terminfälle.
6. **US-Datum „12/8“ wird als 12. August gelesen** (en-04). Qwen hatte das richtige Datum 2026-12-08, aber `Hybrid.merge`
   nimmt das Datum immer aus dem `DateParser`. Der liest Tag/Monat, also 12.8., und weil das vorbei ist, wird daraus 2027-08-12.
   In englischen Texten sollte `M/D` gelten (oder bei Mehrdeutigkeit das Modell bzw. das nähere Datum).
7. **Kurze Chat-Nachrichten ohne Schlüsselwort bleiben unter der Schwelle 0,6** (Regeln: de-04 Bowling, de-07
   Geburtstag, de-10 Abholung, en-12 Movie, alle 0,45). Wochentag/relatives Datum + Uhrzeit + Fragezeichen ist in
   Messengern das typische Muster einer Verabredung. Mit On-Device werden drei davon gerettet.
8. **„6ish“ / „gegen 6“ wird nicht als Uhrzeit erkannt** (en-07). Auf dem On-Device-Weg kennt das Modell 18:00, aber
   `Hybrid.merge` nimmt `parsedStart` (nur Datum) und verwirft die Modell-Uhrzeit. Ohne Uhrzeit ist die Sicherheit dann zu niedrig.
   Merge-Regel: Wenn der Parser nur ein Datum hat und das Modell für *denselben Tag* eine Uhrzeit nennt, sollte die Uhrzeit
   vom Modell übernommen werden.
9. **Mehrtägiges „Conference … Dec 14-16“ als NOTE** (en-06, gemma4) und **wiederkehrendes Yoga als TASK** (en-15, Qwen).
   Das sind Einzelfälle der Modelle.

### C. Falsches Datum oder falsche Uhrzeit (nur Modellweg ohne Regelprüfung)

10. **Voller Prompt: Datum und Uhrzeit ungeprüft vom Modell.** gemma4 rechnet „in two weeks“ als 10.12. (statt 14.12.),
    „every Tuesday … this week“ als Montag 30.11., ignoriert „11am PST“ (20:00 MEZ wäre richtig) und liest „halb 8“ als 07:30
    (dadurch in der Vergangenheit → verworfen). Die Regeln hätten alle vier richtig. Anders als bei On-Device gleicht der
    Cloud/Server-Weg nicht mit dem `DateParser` ab.
11. **`all_day:false` mit reinem Datum ergibt einen Termin um 00:00** (de-07, en-07, gemma4). Das Modell schreibt `"start":"2026-12-05",
    "all_day":false`. `LlmJson.parse` übernimmt `all_day` vom Modell, `decide` prüft das nur mit `requireTimeForEvents`
    (Standard aus). Im Kalender steht dann ein Termin am 5.12. von 00:00 bis 00:00 statt eines ganztägigen.

### D. Titel und Ort

12. **Regel-Titel sind ganze Satzteile:** „Are you free“, „Betreff: Einladung Projekt-Kickoff (Petra)“, „Kleine Änderung:
    Das Teammeeting wird von Donnerstag verschoben“, „Yoga every starting this week at the community center“. Füllwörter am
    Anfang (Betreff:, Einladung:, Erinnerung:, Kleine Änderung:, Reminder:, Are you free, Can we, Let's) und Satzreste
    werden nicht entfernt.
13. **Regel-Orte nach englischen Präpositionen fehlen:** „at the trampoline park“, „at the community center“, „at 221 Baker
    Street, London“, „from FRA“ und „Where: Conference Room B“ fehlen alle. Bei Google-Einladungen wird „@ Thu Dec 10“ als
    Ort genommen (en-03: Ort „Thu Dec 10“) und „Lisbon Dec 14“ enthält das Datum. Auf Deutsch werden „nach Bamberg“ und
    „in Würzburg“ (neben „bei Oma“) nicht oder falsch gewählt.
14. **On-Device-Titel werden ins Deutsche übersetzt, auch wenn das Modell das Wort nicht kennt:** „Stundenrausveranstaltung“
    (Standup), „Betreffungsbesuch zum Geburtstag“, „Flugverbindung“. Der Prompt verlangt Titel in der Nutzersprache. Für ein
    1,5B-Modell ist das zu viel. Die Orte erfindet das Modell weiterhin („Klinik“, „Rathaus“, „Hotel City Center“).
    „Hotel City Center“ übersteht die Ortsprüfung, weil „hotel“ im Text steht.

## Verbesserungsvorschläge (nach Nutzen und Aufwand)

| # | Vorschlag | behebt | Aufwand |
|---|---|---|---|
| 1 | `CANCEL` erweitern: `cancel(?:ling)?\s+(?:our|the|my|today's|tomorrow's)`, `have to cancel`, `can't make it`, `won't make it`, `need to reschedule`; auf Deutsch zusätzlich `muss … absagen`, `sage … ab`. **Gleichzeitig** „absagen“ nicht werten, wenn davor „bitte“, „rechtzeitig“, „vorher“ oder „bei Verhinderung“ steht (Hinweis in einer Bestätigung) | en-19, de-03 (alle Varianten) | klein |
| 2 | Rausch-Wörter für Zustellung: Paket, Sendung, Zustellung, Lieferung, „kommt heute“, Zustellfenster, parcel, delivery, out for delivery, „arriving today“ | de-20 | klein |
| 3 | `Hybrid.merge`: den Modell-Ort erst gegen den Text prüfen und *danach* die Erfindungs-Schutzregel anwenden; unabhängig von der Konfidenz NONE, wenn Regeln **und** Parser nichts finden. Beispiel „bei uns“ im Kurz-Prompt umformulieren, damit kleine Modelle es nicht als Ort kopieren | en-16 | klein |
| 4 | `DateParser`: In englischem Text (bzw. bei englischer Monatsschreibweise sonst im Text) `M/D` lesen; bei echter Mehrdeutigkeit (beide ≤ 12) das nähere zukünftige Datum oder das Modell-Datum nehmen | en-04 | mittel |
| 5 | Cloud/Server-Weg: Datum/Uhrzeit wie bei On-Device mit dem `DateParser` abgleichen. Mindestens dann, wenn der Parser eine Uhrzeit mit Zeitzonen-Kürzel, „in N Wochen“ oder einen Wochentag sicher erkennt und das Modell davon abweicht; Absage-Signale der Regeln (`scores().cancelled`) auch hier anwenden | en-05, en-13, en-15, de-12, de-19 | mittel |
| 6 | `LlmJson.parse`: `allDay = true` erzwingen, wenn `start` keine Uhrzeit hat (Modellangabe `all_day:false` ignorieren); Sekunden und Offsets bereits beim Parsen auf `yyyy-MM-ddTHH:mm` Gerätezeit bringen (heute erst im Kalender-Ziel), damit Duplikatprüfung, Anzeige und Vorlagen einheitlich sind | de-07/en-07 (00:00-Termine) | klein |
| 7 | `Hybrid.merge`: Parser hat nur Datum, Modell hat dasselbe Datum mit Uhrzeit → die Modell-Uhrzeit übernehmen. `DateParser`: „6ish“, „gegen 6“, „so um 6“ als Uhrzeit | en-07 | klein |
| 8 | Regeln: Muster „Wochentag/relatives Datum + Uhrzeit + Aktivitätswort + ?“ in Messengern als Verabredung werten (z. B. +0,15). Prüfen mit `TerminErkennungTest`, dass die Negativfälle sauber bleiben | de-04, de-07, de-10, en-12 | mittel |
| 9 | Regel-Titel: Präfixe (Betreff/Subject, Einladung/Invitation, Erinnerung/Reminder, Kleine Änderung, Are you free, Can we, Let's) und Restwörter nach dem Entfernen des Datums („every“, „starting this week“, „scheduled for, at“) säubern | Titel Regeln | mittel |
| 10 | Regel-Ort: englisch „at the …“, „at <Hausnummer> <Straße>, <Stadt>“, „from <IATA>“, „Where:“/„Wo:“-Zeilen; `@ <Wochentag>` nie als Ort; Datumsreste aus dem Ort entfernen; deutsch „nach <Ort>“ und bei „bei X in Y“ den Ort Y bevorzugen | Ort Regeln | mittel |
| 11 | On-Device-Kurz-Prompt: Titel in der Sprache der *Nachricht* lassen (oder nur kurze Titel übersetzen) statt immer in der Nutzersprache – kleine Modelle erfinden sonst Wörter. Gegenprobe mit diesem Test | en-08, de-07 Titel | klein |
| 12 | Festlegen, was „nächsten Freitag“ an einem Montag heißt (heute: 4.12. laut `DATE_RULES`) und im vollen Prompt mit einem Beispiel verdeutlichen; gemma4 nahm den 11.12. | de-04, en-02 (voller Prompt) | klein |

Nach jeder Änderung sollten `TerminErkennungTest` (78 Altfälle, auf die die Regeln abgestimmt sind) und dieser Test
(40 neue, ungesehene Fälle) laufen. Bei den Altfällen erreichen die Regeln 78/78, hier nur 58 %. Ein Teil davon zeigt also, dass
die Regeln auf die alten Fälle zugeschnitten sind.

## Grenzen dieses Tests

- 40 Fälle sind wenig: Ein Fall entspricht 2,5 Prozentpunkten. Die Unterschiede zwischen den Varianten (58–63 % vollständig
  korrekt) liegen im Rauschen. Die Fehlerarten (A–D) sind belastbarer als die Prozentzahlen.
- Das On-Device-Modell lief in Ollama (Q4_K_M) statt MediaPipe (q8). Leichte Abweichungen sind möglich. Prompt, Template,
  Prefill und Sampling sind gleich.
- Gemessen ist der Weg ab der Analyse für Einzelnachrichten: ohne Chatverlauf, ohne Gesprächs-Zusammenführung und ohne Online-Ortssuche
  (die kann Orte nachträglich ergänzen).
- Laufzeiten stammen von einem Mac, nicht von einem Handy.
