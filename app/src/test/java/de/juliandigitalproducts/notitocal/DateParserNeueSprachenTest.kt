// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.Analyzer
import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.analysis.Decision
import de.juliandigitalproducts.notitocal.analysis.RuleEngine
import de.juliandigitalproducts.notitocal.analysis.TextNormalizer
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/**
 * Erkennung der neuen Sprachen Japanisch, Chinesisch (vereinfacht), Russisch und Türkisch durch den Offline-Detektor
 * ([RuleEngine.analyze] + [Analyzer.decide], Standard-Einstellungen) mit festem „jetzt“: **Mi 02.12.2026 10:00
 * Europe/Berlin**. Alle Nachrichten sind erfunden. Je Sprache Termine (Start, ggf. Ende), Gegenproben (kein Termin) und
 * eine Absage. Bericht: `build/reports/erkennung-neue-sprachen.md`.
 *
 * „nächsten Freitag“ folgt der App-Regel (`DATE_RULES`): der nächste Freitag, nicht der der nächsten Woche; „下周五“,
 * „来週の金曜日“, „haftaya cuma“ und „на следующей неделе в …“ nennen ausdrücklich die nächste Woche.
 */
class DateParserNeueSprachenTest {

  private val jetzt = LocalDateTime.of(2026, 12, 2, 10, 0)
  private val settings = AppSettings()
  private val savedZone = TimeZone.getDefault()

  @Before fun pinZone() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")) }
  @After fun restoreZone() { TimeZone.setDefault(savedZone) }

  /** [start] null = kein Termin erwartet. [absage]: die Nachricht sagt etwas ab. */
  data class Fall(val id: String, val text: String, val start: String?, val end: String? = null, val absage: Boolean = false)

  private val ja = listOf(
    Fall("ja-01", "明日の15時に会議があります", "2026-12-03T15:00"),
    Fall("ja-02", "午後3時に歯医者の予約", "2026-12-02T15:00"),
    Fall("ja-03", "12月5日の19時から飲み会です", "2026-12-05T19:00"),
    Fall("ja-04", "来週の金曜日、14時30分に打ち合わせ", "2026-12-11T14:30"),
    Fall("ja-05", "金曜日の夜7時に食事しましょう", "2026-12-04T19:00"),
    Fall("ja-06", "明後日10時に面接です", "2026-12-04T10:00"),
    Fall("ja-07", "3日後の午前9時に診察", "2026-12-05T09:00"),
    Fall("ja-08", "今夜8時半に駅で待ち合わせ", "2026-12-02T20:30"),
    Fall("ja-09", "12/8（火）18:00 説明会", "2026-12-08T18:00"),
    Fall("ja-10", "土曜日 15:00〜17:00 練習", "2026-12-05T15:00", "2026-12-05T17:00"),
    Fall("ja-11", "次の月曜日の朝9時にミーティング", "2026-12-07T09:00"),
    Fall("ja-12", "2026年12月20日 13時 結婚式", "2026-12-20T13:00"),
    Fall("ja-13", "１５：３０に病院", "2026-12-02T15:30"),
    Fall("ja-14", "10時から12時まで研修です、明日", "2026-12-03T10:00", "2026-12-03T12:00"),
    Fall("ja-n1", "おはようございます！今日もよろしくお願いします", null),
    Fall("ja-n2", "このシャツは今だけ3割引きのセールです", null),
    Fall("ja-n3", "昨日の映画は面白かった", null),
    Fall("ja-n4", "作業に3時間かかりました", null),
    Fall("ja-a1", "明日の会議は中止になりました", null, absage = true),
  )

  private val zh = listOf(
    Fall("zh-01", "明天下午3点开会", "2026-12-03T15:00"),
    Fall("zh-02", "后天上午10点半面试", "2026-12-04T10:30"),
    Fall("zh-03", "下周五晚上7点聚餐", "2026-12-11T19:00"),
    Fall("zh-04", "12月5号下午两点见面", "2026-12-05T14:00"),
    Fall("zh-05", "周六中午12点一起吃饭吧", "2026-12-05T12:00"),
    Fall("zh-06", "今晚8点看电影", "2026-12-02T20:00"),
    Fall("zh-07", "3天后上午9点去看医生", "2026-12-05T09:00"),
    Fall("zh-08", "星期天下午4点15分音乐会", "2026-12-06T16:15"),
    Fall("zh-09", "这周四15:30开会", "2026-12-03T15:30"),
    Fall("zh-10", "大后天晚上六点生日聚会", "2026-12-05T18:00"),
    Fall("zh-11", "2026年12月18日 19:00 婚礼", "2026-12-18T19:00"),
    Fall("zh-12", "明天下午2点到4点培训", "2026-12-03T14:00", "2026-12-03T16:00"),
    Fall("zh-13", "周末去看演唱会，晚上8点开始", "2026-12-05T20:00"),
    Fall("zh-14", "下周一上午9点开会", "2026-12-07T09:00"),
    Fall("zh-n1", "早上好！今天天气不错", null),
    Fall("zh-n2", "我有3点建议，你看看", null),
    Fall("zh-n3", "验证码：482913，5分钟内有效", null),
    Fall("zh-n4", "快一点好吗", null),
    Fall("zh-a1", "明天的会议取消了", null, absage = true),
  )

  private val ru = listOf(
    Fall("ru-01", "Встреча завтра в 15:00", "2026-12-03T15:00"),
    Fall("ru-02", "В пятницу в 19:30 ужин у Ани", "2026-12-04T19:30"),
    Fall("ru-03", "Собрание 5 декабря в 10 часов", "2026-12-05T10:00"),
    Fall("ru-04", "Послезавтра в 3 часа дня у стоматолога", "2026-12-04T15:00"),
    Fall("ru-05", "В следующую пятницу в 18:00 концерт", "2026-12-04T18:00"),
    Fall("ru-06", "Сегодня вечером в 8 созвон", "2026-12-02T20:00"),
    Fall("ru-07", "Через 3 дня в 9 утра приём у врача", "2026-12-05T09:00"),
    Fall("ru-08", "Завтра в половине четвёртого тренировка", "2026-12-03T15:30"),
    Fall("ru-09", "Встретимся в субботу в 12:00 у входа в парк", "2026-12-05T12:00"),
    Fall("ru-10", "Совещание 07.12.2026 в 11:00", "2026-12-07T11:00"),
    Fall("ru-11", "в воскресенье в 7 вечера день рождения", "2026-12-06T19:00"),
    Fall("ru-12", "На следующей неделе в понедельник в 9:30 собеседование", "2026-12-07T09:30"),
    Fall("ru-13", "Завтра с 10:00 до 12:00 семинар", "2026-12-03T10:00", "2026-12-03T12:00"),
    Fall("ru-14", "Через неделю в 14:00 экзамен", "2026-12-09T14:00"),
    Fall("ru-n1", "Доброе утро! Хорошего дня", null),
    Fall("ru-n2", "Охрана окружающей среды важна для всех", null),
    Fall("ru-n3", "Скидка 30% только сегодня! Промокод ZIMA", null),
    Fall("ru-n4", "Мы вчера были в кино, было здорово", null),
    Fall("ru-a1", "Тренировка завтра отменяется", null, absage = true),
  )

  private val tr = listOf(
    Fall("tr-01", "Yarın saat 15.00'te toplantı var", "2026-12-03T15:00"),
    Fall("tr-02", "Cuma günü saat 19:30'da akşam yemeği", "2026-12-04T19:30"),
    Fall("tr-03", "5 Aralık'ta saat 10.00'da randevunuz var", "2026-12-05T10:00"),
    Fall("tr-04", "Yarın akşam 7'de sinemaya gidelim mi?", "2026-12-03T19:00"),
    Fall("tr-05", "Öbür gün saat 14:00 doktor randevusu", "2026-12-04T14:00"),
    Fall("tr-06", "Haftaya cuma saat 18:00 konser", "2026-12-11T18:00"),
    Fall("tr-07", "3 gün sonra saat 9'da sınav", "2026-12-05T09:00"),
    Fall("tr-08", "Bu akşam 20:30'da buluşalım", "2026-12-02T20:30"),
    Fall("tr-09", "Cumartesi saat 12'de kahvaltıya gel", "2026-12-05T12:00"),
    Fall("tr-10", "Pazar günü saat 16:00 doğum günü partisi", "2026-12-06T16:00"),
    Fall("tr-11", "12 Aralık 2026 saat 13.30 düğün", "2026-12-12T13:30"),
    Fall("tr-12", "Pazartesi 10:00-11:30 toplantı", "2026-12-07T10:00", "2026-12-07T11:30"),
    Fall("tr-13", "Salı sabah 9'da görüşme", "2026-12-08T09:00"),
    Fall("tr-14", "Gelecek hafta çarşamba saat 15:00 mülakat", "2026-12-09T15:00"),
    Fall("tr-n1", "Günaydın! İyi günler", null),
    Fall("tr-n2", "Pazara gidiyorum, bir şey lazım mı?", null),
    Fall("tr-n3", "%50 indirim! Kampanya sadece bugün", null),
    Fall("tr-n4", "Çıkış kapısı nerede?", null),
    Fall("tr-a1", "Yarınki toplantı iptal edildi", null, absage = true),
  )

  /**
   * Zweite Runde, geschrieben nach dem Umbau und ohne vorher zu messen: zeigt, wie gut die Regeln auf neue Formulierungen
   * übertragen. Nur gemessen und berichtet (`build/reports/erkennung-neue-sprachen-ungesehen.md`); rot wird der Test
   * nur bei einem falschen Termin aus einer Gegenprobe.
   */
  private val ungesehen = listOf(
    Fall("ja-u1", "明日19時、渋谷駅で集合", "2026-12-03T19:00"),
    Fall("ja-u2", "12月10日（木）午後2時からセミナーを開催します", "2026-12-10T14:00"),
    Fall("ja-u3", "今週の土曜日、10時半にカフェで会おう", "2026-12-05T10:30"),
    Fall("ja-u4", "あさっての夕方6時に電話します", "2026-12-04T18:00"),
    Fall("ja-u5", "来週月曜 9:00 朝会", "2026-12-07T09:00"),
    Fall("ja-un", "この商品は3日以内に発送します", null),
    Fall("zh-u1", "周五下午三点半在公司开会", "2026-12-04T15:30"),
    Fall("zh-u2", "明晚七点半吃饭，老地方", "2026-12-03T19:30"),
    Fall("zh-u3", "12月24日晚上6点平安夜聚会", "2026-12-24T18:00"),
    Fall("zh-u4", "下星期三上午十点面试，别迟到", "2026-12-09T10:00"),
    Fall("zh-u5", "两天后晚上9点视频会议", "2026-12-04T21:00"),
    Fall("zh-un", "这个房间号是5号", null),
    Fall("ru-u1", "Не забудь: в четверг в 17:30 родительское собрание", "2026-12-03T17:30"),
    Fall("ru-u2", "Давай встретимся завтра около 6 вечера в кафе", "2026-12-03T18:00"),
    Fall("ru-u3", "Запись к врачу на 10 декабря в 8:15", "2026-12-10T08:15"),
    Fall("ru-u4", "В эту субботу в 11 утра забираем машину из сервиса", "2026-12-05T11:00"),
    Fall("ru-u5", "Созвон через 2 часа", "2026-12-02T12:00"),
    Fall("ru-un", "Я живу на 5 этаже", null),
    Fall("tr-u1", "Perşembe saat 17.30'da veli toplantısı var", "2026-12-03T17:30"),
    Fall("tr-u2", "Yarın öğlen 12'de kahve içelim mi?", "2026-12-03T12:00"),
    Fall("tr-u3", "10 Aralık Perşembe saat 9:15 diş hekimi randevusu", "2026-12-10T09:15"),
    Fall("tr-u4", "Bu cumartesi akşam 8'de parti var, gelsene!", "2026-12-05T20:00"),
    Fall("tr-u5", "2 saat sonra toplantı başlıyor", "2026-12-02T12:00"),
    Fall("tr-un", "Bu ürün 3 gün içinde kargoda", null),
  )

  @Test
  fun ungesehen() {
    val rs = lauf("ungesehen", ungesehen)
    val falscheTermine = rs.filter { it.fall.start == null && !it.ok }
    assertTrue(falscheTermine.joinToString("\n") { "${it.fall.id}: ${it.problem}" }, falscheTermine.isEmpty())
  }

  data class Ergebnis(val fall: Fall, val ok: Boolean, val problem: String, val kind: Kind, val decision: Decision, val start: String?, val end: String?, val titel: String)

  private fun pruefe(f: Fall): Ergebnis {
    val d = RuleEngine.analyze(f.text, "", jetzt, settings.defaultEventMinutes, settings.addressSuggestions)
    val o = Analyzer.decide(d, f.text, settings, jetzt)
    val det = o.detection
    val istTermin = det.kind == Kind.EVENT && o.decision != Decision.IGNORE
    val probleme = mutableListOf<String>()
    if (f.start != null) {
      if (!istTermin) probleme += "kein Termin (${det.kind}/${o.why})"
      else {
        if (det.start != f.start) probleme += "Start ${det.start} statt ${f.start}"
        if (f.end != null && det.end != f.end) probleme += "Ende ${det.end} statt ${f.end}"
      }
    } else if (istTermin) {
      probleme += "falscher Termin ${det.start} '${det.title}'"
    }
    if (f.absage && !RuleEngine.isCancellation(TextNormalizer.normalize(f.text).lowercase())) probleme += "Absage nicht erkannt"
    return Ergebnis(f, probleme.isEmpty(), probleme.joinToString("; "), det.kind, o.decision, det.start, det.end, det.title)
  }

  private fun lauf(sprache: String, faelle: List<Fall>): List<Ergebnis> {
    val rs = faelle.map { pruefe(it) }
    val cell = { s: String? -> s.orEmpty().replace("|", "\\|").replace("\n", " ") }
    val md = buildString {
      appendLine("## $sprache: ${rs.count { it.ok }}/${rs.size} korrekt (jetzt = $jetzt Europe/Berlin)")
      appendLine()
      appendLine("| id | Nachricht | Ergebnis | Start | Ende | Titel | OK |")
      appendLine("|---|---|---|---|---|---|---|")
      rs.forEach { r ->
        appendLine("| ${r.fall.id} | ${cell(r.fall.text)} | ${r.kind}/${r.decision} | ${cell(r.start)} | ${cell(r.end)} | ${cell(r.titel)} | ${if (r.ok) "✅" else "❌ " + cell(r.problem)} |")
      }
      appendLine()
    }
    File("build/reports").mkdirs()
    File("build/reports/erkennung-neue-sprachen-$sprache.md").writeText(md)
    println(md)
    return rs
  }

  private fun alleRichtig(sprache: String, faelle: List<Fall>) {
    val falsch = lauf(sprache, faelle).filterNot { it.ok }
    assertTrue(falsch.joinToString("\n") { "${it.fall.id} ${it.fall.text}: ${it.problem}" }, falsch.isEmpty())
  }

  @Test fun japanisch() = alleRichtig("ja", ja)
  @Test fun chinesisch() = alleRichtig("zh", zh)
  @Test fun russisch() = alleRichtig("ru", ru)
  @Test fun tuerkisch() = alleRichtig("tr", tr)

  /** Bausteine des Parsers direkt (ohne Punktesystem): Uhrzeiten und Daten, die oben nicht vorkommen. */
  @Test
  fun parserBausteine() {
    val zone = ZoneId.of("Europe/Berlin")
    fun p(t: String) = DateParser.parse(t, jetzt, zone = zone)
    assertEquals("15:30", p("15時30分").time.toString())
    assertEquals("20:00", p("夜8時").time.toString())
    assertEquals("13:00", p("中午1点").time.toString())
    assertEquals("10:15", p("上午十点一刻").time.toString())
    assertEquals("23:00", p("завтра в 11 ночи").time.toString())
    assertEquals("2026-12-12", p("12-го декабря").date.toString())
    assertEquals("2026-12-02", p("bugün saat 17:00").date.toString())
    assertEquals("17:00", p("bugün saat 17:00").time.toString())
    // "saat 10.12" ist eine Uhrzeit, kein Datum (10. Dezember).
    assertEquals("10:12", p("saat 10.12'de").time.toString())
    assertEquals(null, p("saat 10.12'de").date?.takeIf { it.monthValue == 12 && it.dayOfMonth == 10 })
    // "一点" ohne Tageszeit ist „ein bisschen“, „3点建议“ sind drei Punkte.
    assertEquals(null, p("早一点来").time)
    assertEquals(null, p("我有3点建议").time)
    // „pazar“ (Markt) und „среды“ (Umwelt) ohne Zeitangabe sind kein Wochentag.
    assertEquals(null, p("pazardan domates aldım").date)
    assertEquals(null, p("защита окружающей среды").date)
    assertEquals("2026-12-06", p("bu pazar").date.toString())
    assertEquals("2026-12-02", p("в среду в 18:00").date.toString())
  }

  /** Türkische Wörter mit „Çı“/„Çİ“ sind kein Byte-Text kleiner Modelle (sonst „Çıkış“ → „Ǐkış“). */
  @Test
  fun tuerkischBleibtHeil() {
    assertEquals("Çıkış kapısı", TextNormalizer.normalize("Çıkış kapısı"))
    assertEquals("ÇİFTLİK", TextNormalizer.normalize("ÇİFTLİK"))
    // Die bisherige Reparatur bleibt: „Ã¼“ → „ü“.
    assertEquals("Grüße", TextNormalizer.normalize("GrÃ¼ÃŸe"))
  }

  /** Bestehende Sprachen werden durch die neuen Muster nicht anders gelesen. */
  @Test
  fun bestehendeSprachenUnveraendert() {
    val zone = ZoneId.of("Europe/Berlin")
    assertEquals("2026-12-04T19:30", DateParser.parse("nächsten Freitag um 19:30", jetzt, zone = zone).let { "${it.date}T${it.time}" })
    assertEquals("2026-12-03T15:00", DateParser.parse("Treffen morgen in der Bar um 15 Uhr", jetzt, zone = zone).let { "${it.date}T${it.time}" })
    assertFalse(RuleEngine.isCancellation("das ist mir egal"))
  }
}
