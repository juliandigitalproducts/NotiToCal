# Erkennung der neuen Sprachen: Japanisch, Chinesisch (vereinfacht), Russisch, Türkisch

Stand 03.12.2026, Branch `erkennung-neue-sprachen`. Betrifft nur die Offline-Erkennung (Regeln/Vorfilter), nicht die
Übersetzung der Oberfläche (`tools/i18n`) und nicht die KI-Prompts (`Llm.kt`).

## Was die Regeln jetzt verstehen

| | Japanisch | Chinesisch | Russisch | Türkisch |
|---|---|---|---|---|
| Wochentage | 月曜日…日曜日, 月曜, 来週の/今週の/次の金曜日 | 星期一…星期天, 周一…周日, 礼拜, 下周五/这周五/上周五 | понедельник…воскресенье mit Fällen (пятница/пятницу/пятницы/по пятницам), следующую/эту/прошлую | pazartesi…pazar, auch ohne Sonderzeichen (carsamba), cumaya, cuma günü, bu/gelecek/geçen |
| Monate, Datum | 12月5日, 2026年12月5日, 12/5（土）(Monat/Tag), 5日 | 12月5日/12月5号, 2026年…, 5号 (nicht 3号楼, 5号线) | 5 декабря, 5-го декабря, в декабре, 07.12.2026 | 5 Aralık, 5 Aralık'ta, Aralıkta, 12 Aralık 2026 |
| relativ | 今日, 明日/あした, 明後日/あさって, しあさって, 今夜/今晩, 来週, 週末, 3日後, 2週間後, 3時間後 | 今天, 明天, 后天, 大后天, 今晚/明晚, 下周/下星期, 周末, 3天后, 两天后, 2小时后 | сегодня, завтра, послезавтра, сегодня вечером, на следующей неделе, в выходные, через 3 дня / через неделю / через час | bugün, yarın (yarınki, yarına), öbür gün, yarından sonra, bu akşam/bu gece, haftaya, gelecek hafta, hafta sonu, 3 gün sonra |
| Uhrzeit | 15時, 15時30分, 3時半, 午後3時, 朝9時, 夜7時, 15:30, １５：３０, 10時から12時まで | 3点, 下午3点, 晚上8点半, 3点15分, 十点一刻, 中午12点, 15:30, 2点到4点 | в 15:00, в 15 часов, в 3 часа дня, в 7 вечера, в 9 утра, в 11 ночи, в 15.30, (по)ловина четвёртого, с 10:00 до 12:00 | saat 15.00, saat 15:30'da, saat 3'te, akşam 7'de, 10:00-11:30 |
| Tageszeit ohne Uhrzeit | 朝, 夕方, 夜, 昼 | 上午, 下午, 晚上, 中午 | утром, днём, вечером, в полдень | sabah, öğleden sonra, akşam, öğle |
| Signalwörter (`Lexicon`) | 会議, 打ち合わせ, 予約, 面接 … | 开会, 见面, 预约, 面试 … | встреча, собрание, приём, врач … (mit Fällen) | toplantı, randevu, buluşma, görüşme … (mit Endungen) |
| Absage | 中止, キャンセルになりました, 休講 | 取消了, 已取消, 不去了 | отменяется, отменили, не состоится | iptal edildi, yapılmayacak |
| Gegenproben | Grüße (おはよう, こんばんは), 3時間 (Dauer), 3日以内 | 早上好/晚安, 一点 („ein bisschen“), 3点建议 (drei Punkte), Codes | доброе утро, окружающей среды (Umwelt, nicht Mittwoch) | günaydın, iyi akşamlar, pazara („zum Markt“, nicht Sonntag) |

„в следующую пятницу“ und „gelecek cuma“ folgen der App-Regel für „nächsten Freitag“ (der nächste Freitag). Ausdrücklich
die nächste Woche meinen 下周五, 来週の金曜日, haftaya cuma, „на следующей неделе в понедельник“.

## Wie es gebaut ist

- **Chinesisch/Japanisch ohne Leerzeichen:** `\b` greift zwischen Schriftzeichen und Ziffern nicht („明天15:00“). Der
  `DateParser` arbeitet deshalb mit zwei gleich langen Texten: die CJK-Muster lesen den Originaltext, alle anderen Muster
  einen Text, in dem chinesische/japanische Zeichen durch Leerzeichen ersetzt sind. Für Texte ohne CJK-Zeichen ist das
  derselbe Text wie bisher – die bestehenden Sprachen sehen keine Änderung. Vollbreite Ziffern („１５：３０“) werden vorher
  auf ASCII gefaltet (gleiche Länge, Spans bleiben gültig).
- **Russisch/Türkisch** stehen in den bestehenden Listen (Wochentage, Monate, relative Wörter, Tageszeiten) plus eigene
  Uhrzeitmuster (`RU_HOUR`, `RU_HALF`, `TR_SAAT`, `TR_SUFFIX_HOUR`) und die nachgestellten türkischen Zeitspannen
  (`IN_N_TR`). Ein nacktes „в 5“ zählt nur mit einem Datum („завтра в 5“), wie „ab 3“ im Deutschen. „saat 10.12“ ist eine
  Uhrzeit, kein 10. Dezember.
- **Doppeldeutige Wörter:** „pazar“ (Markt/Sonntag) und „среда/среду/среды“ (Umwelt/Mittwoch) zählen nur mit Präfix,
  Präposition oder Uhrzeit. Chinesische Zahlwörter vor 点 nur mit Tageszeit, 钟 oder Minuten („一点“ = „ein bisschen“).
- **`RuleEngine` (zwei kleine Haken, nötig für die Signalwörter):** `containsWord` sucht CJK-Wörter als Teilstring (ohne
  Leerzeichen gibt es keine Wortgrenzen), `isCancellation` fragt zusätzlich `Lexicon.cancelled` ab.
- **`TextNormalizer` (Kyrillisch/Türkisch):** Die Byte-Reparatur für kleine Modelle las türkisches „Çı“/„Çİ“ als UTF-8
  („Çıkış“ → „Ǐkış“). Ein großes Ç/Ö/Ü/Â/Î/Û vor ı/İ wird jetzt nicht mehr als Byte-Folge gelesen; „Ã¼“ → „ü“ bleibt.

## Messung

Test `app/src/test/java/de/juliandigitalproducts/notitocal/DateParserNeueSprachenTest.kt`, echter Detektor
(`RuleEngine.analyze` + `Analyzer.decide`, Standard-Einstellungen), festes „jetzt“ **Mi 02.12.2026 10:00 Europe/Berlin**,
nur erfundene Nachrichten. Berichte unter `app/build/reports/erkennung-neue-sprachen-*.md`.

| Satz | ja | zh | ru | tr |
|---|---|---|---|---|
| Hauptsatz (14 Termine, 4 Gegenproben, 1 Absage je Sprache) | 19/19 | 19/19 | 19/19 | 19/19 |
| erster Lauf des Hauptsatzes, vor drei Code-Korrekturen | 18/19 | 18/19 | 18/19 | 19/19 |
| ungesehene Runde (5 Termine + 1 Gegenprobe je Sprache), blind gemessen | 3/6 | 6/6 | 5/6 | 6/6 |
| ungesehene Runde nach Ergänzung von Vokabular | 6/6 | 6/6 | 5/6 | 6/6 |

Korrekturen nach dem ersten Lauf (Ursache im Code, keine Erwartung geändert): „〜“ zwischen zwei Uhrzeiten wurde
ausgeblendet (ja-10), „12点一起“ las „一“ als Minute (zh-05), „стоматолога“ (Genitiv) fehlte im Vokabular (ru-04).
In der Blindrunde stimmten alle Daten und Uhrzeiten; die Fehler waren fehlende Signalwörter (集合, 電話します, 朝会), die
danach ergänzt wurden – diese Fälle sind damit nicht mehr „ungesehen“.

Bestehende Tests vorher/nachher (gezielt: `TerminErkennungTest`, `Erkennung*Test`, `RuleEngineTest`,
`TerminParserGuardsTest`, `GreetingsAndScreenshotsTest`):

| | vorher | nachher |
|---|---|---|
| `TerminErkennungTest` | 78/78 vollständig korrekt | 78/78, Bericht zeilengleich |
| `Erkennung40Test` (Regeln) | 27/40 vollständig, 34/40 Termin ja/nein, 0 FP | identisch, Einzelergebnisse zeilengleich |
| gezielte Testklassen | 108 Tests, 0 Fehler | 108 + 8 neue Tests, 0 Fehler |

## Offen

- **Titel** für ja/zh/ru enthalten Reste („、渋谷駅で集合“, „起吃饭吧“, „В у стоматолога“): `TitleBuilder`/Titelbau in der
  `RuleEngine` kennen die neuen Sprachen nicht (Zuständigkeit Stile/Haupt-Session).
- **Orte** in den neuen Sprachen werden von den Regeln kaum erkannt (`LOCATION_PREFIX` erwartet lateinische
  Großbuchstaben; Zuständigkeit Ortserkennung).
- **Verschiebungen:** Wörter wie перенесли, ertelendi, 改期, 変更 werden als Verschiebung erkannt, das alte Datum („statt
  Dienstag“) wird aber nur auf Deutsch/Englisch ausgeblendet.
- **Rückblick/Vergangenheit** (вчера, dün, 昨天, 昨日) steht nicht in `RuleEngine.PAST_ONLY`; Gegenproben ohne Datum
  sind trotzdem kein Termin.
- Nicht unterstützt: russische Wochentagskürzel (пн, вт …), „без четверти пять“, türkisch „ayın 5'i“, „5.12'de“, Spannen
  „10'dan 12'ye“, „15.00“ ohne „saat“/Endung; chinesisch „下个月5号“; japanische Kanji-Zahlen bei Uhrzeiten („三時“) und
  Ära-Jahre (令和8年).
- ru-u4 „В эту субботу в 11 утра забираем машину из сервиса“: Datum und Zeit stimmen, aber ohne Terminwort bleibt es unter
  der Schwelle (allgemeines „сервис“ bewusst nicht aufgenommen).
- Nicht getestet: On-Device-/Cloud-Engines mit den neuen Sprachen (brauchen Modell bzw. Schlüssel).
