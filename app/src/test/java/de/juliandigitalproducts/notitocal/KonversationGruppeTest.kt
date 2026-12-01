// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Julian Digital Products

package de.juliandigitalproducts.notitocal

import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator
import de.juliandigitalproducts.notitocal.analysis.ConversationAggregator.SessionMessage
import de.juliandigitalproducts.notitocal.analysis.DateParser
import de.juliandigitalproducts.notitocal.data.AppSettings
import de.juliandigitalproducts.notitocal.model.SourceType
import de.juliandigitalproducts.notitocal.places.PlaceRecall
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/**
 * Terminerkennung über mehrere Nachrichten eines Gruppenchats (30.11.2026): ein Faden je Gruppe, 14 Tage, Teilnehmer im
 * Titel (mehr als drei: Gruppenname), "der 4te" als nächster 4. (mit Uhrzeit), Kontextabbruch nach einem Termin.
 */
class KonversationGruppeTest {
  private val s = AppSettings()
  private val zone = ZoneId.of("Europe/Berlin")
  private val savedZone = TimeZone.getDefault()
  private val savedLocale = Locale.getDefault()

  @Before fun setUp() {
    TimeZone.setDefault(TimeZone.getTimeZone(zone))
    Locale.setDefault(Locale.GERMANY)
    ConversationAggregator.clearAll()
  }

  @After fun tearDown() {
    TimeZone.setDefault(savedZone)
    Locale.setDefault(savedLocale)
    ConversationAggregator.clearAll()
  }

  private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

  /** Wie die Pipeline: Absender "Person @ Gruppe", eigene Nachrichten kommen nicht als Benachrichtigung. */
  private fun add(person: String, text: String, at: LocalDateTime, group: String = "Kinogruppe") =
    ConversationAggregator.addMessageAndEvaluate(
      SourceType.NOTIFICATION, "com.whatsapp", "$person @ $group", text, ms(at), nowDateTime = at, s = s, isGroup = true,
    )

  @Test fun beispielAusDemChat() {
    val start = LocalDateTime.of(2026, 11, 29, 12, 0)
    add("Person2", "Hat jemand Lust auf Kino", start)
    add("Person3", "ja", start.plusMinutes(2))
    add("Person2", "Marktplatz", start.plusHours(26))
    add("Person2", "14 Uhr", start.plusHours(26).plusMinutes(3))
    val st = add("Person3", "der 4te", start.plusHours(26).plusMinutes(5))

    assertEquals(5, st.messageCount)
    assertEquals(LocalDate.of(2026, 12, 4), st.date)
    assertEquals(LocalTime.of(14, 0), st.time)
    assertEquals("Marktplatz", st.street)
    assertEquals(listOf("Person2", "Person3"), st.participants)
    assertEquals("Kinogruppe", st.chatName)
    assertEquals("Kino mit Person2 und Person3", st.peopleTitle)
    assertTrue(st.promotable)
  }

  @Test fun ohneEigeneNachrichtFehltDasThemaAberDerTerminEntsteht() {
    // "Hat jemand Lust auf Kino" schrieb ich selbst: das sieht die App nicht. Es bleibt ein Treffen.
    val start = LocalDateTime.of(2026, 11, 29, 12, 0)
    add("Person2", "ja", start)
    add("Person2", "Marktplatz", start.plusHours(26))
    add("Person2", "14 Uhr", start.plusHours(26).plusMinutes(3))
    val st = add("Person3", "der 4te", start.plusHours(26).plusMinutes(5))
    assertEquals(LocalDate.of(2026, 12, 4), st.date)
    assertEquals(LocalTime.of(14, 0), st.time)
    assertEquals("Treffen mit Person2 und Person3", st.peopleTitle)
    assertTrue(st.promotable)
  }

  private fun derVierteUm14(now: LocalDateTime): LocalDate? {
    ConversationAggregator.clearAll()
    add("Person2", "Kino?", now.minusMinutes(3))
    add("Person2", "14 Uhr", now.minusMinutes(2))
    return add("Person3", "der 4te", now).date
  }

  @Test fun naechsterVierterMitUhrzeit() {
    assertEquals(LocalDate.of(2026, 12, 4), derVierteUm14(LocalDateTime.of(2026, 12, 3, 10, 0)))
    assertEquals(LocalDate.of(2026, 12, 4), derVierteUm14(LocalDateTime.of(2026, 12, 4, 13, 59)))
    assertEquals(LocalDate.of(2027, 1, 4), derVierteUm14(LocalDateTime.of(2026, 12, 4, 14, 1)))
    assertEquals(LocalDate.of(2027, 1, 4), derVierteUm14(LocalDateTime.of(2026, 12, 5, 9, 0)))
  }

  @Test fun derVierteImDateParser() {
    val vorher = LocalDateTime.of(2026, 12, 3, 10, 0)
    val danach = LocalDateTime.of(2026, 12, 4, 14, 1)
    assertEquals(LocalDate.of(2026, 12, 4), DateParser.parse("der 4te", vorher).date)
    assertEquals(LocalDate.of(2026, 12, 4), DateParser.parse("der 4.", vorher).date)
    assertEquals(LocalDate.of(2027, 1, 4), DateParser.parse("der 4te um 14 Uhr", danach).date)
    assertEquals(LocalDate.of(2027, 1, 4), DateParser.parse("am 4ten um 14 Uhr", danach).date)
    assertEquals(LocalDate.of(2026, 12, 4), DateParser.parse("am 4ten um 15 Uhr", danach).date)
    // Without an ordinal ending "der" is no date.
    assertNull(DateParser.parse("der 2 Kinder", vorher).date)
    // The 31st in a month with 30 days: its last day.
    assertEquals(LocalDate.of(2027, 2, 28), DateParser.nextDayOfMonth(LocalDate.of(2027, 1, 31), 31))
  }

  @Test fun mehrAlsDreiPersonenGruppenname() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    listOf("Anna", "Ben", "Cem", "Dora").forEachIndexed { i, p -> add(p, if (i == 0) "Kino am 4ten?" else "ja", t.plusMinutes(i.toLong()), group = "Filmclub") }
    val st = add("Anna", "um 20 Uhr", t.plusMinutes(10), group = "Filmclub")
    assertEquals("Kino mit Filmclub", st.peopleTitle)
    // Three people are named.
    ConversationAggregator.clearAll()
    listOf("Anna", "Ben", "Cem").forEachIndexed { i, p -> add(p, if (i == 0) "Kino am 4ten?" else "ja", t.plusMinutes(i.toLong()), group = "Filmclub") }
    assertEquals("Kino mit Anna, Ben und Cem", add("Anna", "um 20 Uhr", t.plusMinutes(10), group = "Filmclub").peopleTitle)
  }

  @Test fun direktchatNenntDiePerson() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    ConversationAggregator.addMessageAndEvaluate(SourceType.NOTIFICATION, "com.whatsapp", "Anna", "Kino am 4ten?", ms(t), nowDateTime = t, s = s)
    val st = ConversationAggregator.addMessageAndEvaluate(SourceType.NOTIFICATION, "com.whatsapp", "Anna", "um 20 Uhr", ms(t.plusMinutes(1)), nowDateTime = t.plusMinutes(1), s = s)
    assertEquals("Kino mit Anna", st.peopleTitle)
    assertNull(st.chatName)
  }

  @Test fun vierzehnTageFenster() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    // After a long pause only an answer about the plan continues it (see the three-hour rule below).
    add("Person2", "Kino?", t.minusDays(13))
    assertEquals(2, add("Person3", "ja, um 20 Uhr", t).messageCount)
    ConversationAggregator.clearAll()
    add("Person2", "Kino?", t.minusDays(15))
    assertEquals(1, add("Person3", "ja, um 20 Uhr", t).messageCount)
  }

  @Test fun kontextabbruchNachTermin() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    add("Person2", "Kino am 4ten?", t)
    val st = add("Person3", "ja, um 20 Uhr", t.plusMinutes(1))
    assertTrue(st.promotable)
    ConversationAggregator.closeThread(SourceType.NOTIFICATION, "com.whatsapp", "Person3 @ Kinogruppe", true, ms(t.plusMinutes(1)))
    // The next message starts a new thread; the old ones do not come back, not even from the history.
    val next = ConversationAggregator.addMessageAndEvaluate(
      SourceType.NOTIFICATION, "com.whatsapp", "Person2 @ Kinogruppe", "super", ms(t.plusMinutes(5)), nowDateTime = t.plusMinutes(5), s = s,
      isGroup = true,
      history = { listOf(SessionMessage("Person2 @ Kinogruppe", "Kino am 4ten?", ms(t)), SessionMessage("Person3 @ Kinogruppe", "ja, um 20 Uhr", ms(t.plusMinutes(1)))) },
    )
    assertEquals(1, next.messageCount)
    assertFalse(next.promotable)
  }

  @Test fun frageUndAntwortNurInnerhalbVonDreiStunden() {
    // 1.1.: Frage nach einem Treffen. 4.1.: eine andere Frage, die Antwort "6" gehört zu ihr, nicht zum Treffen.
    val t = LocalDateTime.of(2027, 1, 1, 10, 0)
    add("Person1", "wann treffen wir uns?", t)
    add("Person3", "wie alt ist dein handy?", t.plusDays(3))
    val st = add("Person2", "6", t.plusDays(3).plusMinutes(5))
    // The Handy question and its answer stay outside the plan.
    assertEquals(1, st.messageCount)
    assertNull(st.time)
    assertNull(st.date)
    assertEquals(listOf("Person1"), st.participants)
    assertFalse(st.promotable)
  }

  @Test fun nachLangerPauseGehtDerPlanNurMitPlanbezugWeiter() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    add("Person2", "Kino am Samstag?", t)
    // A day later something else: the plan is forgotten …
    assertEquals(1, add("Person3", "hast du die Fotos noch?", t.plusDays(1)).messageCount)
    // … and "ja klar" answers the photo question, it does not confirm the cinema.
    assertEquals(1, add("Person2", "ja klar", t.plusDays(1).plusMinutes(30)).messageCount)
    ConversationAggregator.clearAll()
    add("Person2", "Kino am Samstag?", t)
    // A day later an answer about the plan ("um 20 Uhr") continues it.
    val st = add("Person3", "um 20 Uhr", t.plusDays(1))
    assertEquals(2, st.messageCount)
    assertEquals(LocalTime.of(20, 0), st.time)
    assertTrue(st.promotable)
  }

  private fun msg(i: Int, text: String, at: LocalDateTime) = SessionMessage("P$i @ Kinogruppe", text, ms(at))

  @Test fun mehrAlsZehnNachrichtenDazwischenTrennenDenKontext() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    val plan = listOf(msg(1, "Kino am Samstag?", t))
    val chatter = (1..11).map { msg(2, "lol $it", t.plusMinutes(10L + it)) }
    // Eleven other messages, then "um 20 Uhr" (a time, but no question about the plan): a new context.
    val after = ConversationAggregator.evaluateThread(plan + chatter + msg(3, "um 20 Uhr", t.plusMinutes(40)), t.plusMinutes(40), s)
    assertEquals(1, after.messageCount)
    assertFalse(after.promotable)
    // Ten in between are still the same conversation.
    val ten = ConversationAggregator.evaluateThread(plan + chatter.take(10) + msg(3, "um 20 Uhr", t.plusMinutes(40)), t.plusMinutes(40), s)
    assertEquals(LocalTime.of(20, 0), ten.time)
    assertTrue(ten.promotable)
  }

  @Test fun passendeFrageMitSofortigerAntwortHoltDenPlanZurueck() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    val plan = listOf(msg(1, "Kino am Samstag?", t))
    val chatter = (1..15).map { msg(2, "lol $it", t.plusHours(it.toLong())) }
    val question = msg(1, "wann gehen wir ins Kino?", t.plusDays(3))
    val answer = msg(3, "20 Uhr", t.plusDays(3).plusMinutes(2))
    val st = ConversationAggregator.evaluateThread(plan + chatter + question + answer, t.plusDays(3).plusMinutes(2), s)
    assertEquals(3, st.messageCount)
    assertEquals(LocalDate.of(2026, 12, 5), st.date)
    assertEquals(LocalTime.of(20, 0), st.time)
    assertTrue(st.promotable)
    // Without the answer right after it, the question alone does not bring the old plan back.
    val noAnswer = ConversationAggregator.evaluateThread(plan + chatter + question, t.plusDays(3), s)
    assertEquals(1, noAnswer.messageCount)
  }

  @Test fun schwacherAnschlussNachPauseIstUnsicher() {
    // "Marktplatz" a day later continues the plan, but only by a place: the local model is asked.
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    val st = ConversationAggregator.evaluateThread(
      listOf(msg(1, "Kino am 4ten?", t), msg(2, "ja", t.plusMinutes(1)), msg(2, "Marktplatz", t.plusDays(1)), msg(2, "14 Uhr", t.plusDays(1).plusMinutes(2))),
      t.plusDays(1).plusMinutes(2), s,
    )
    assertTrue(st.promotable)
    assertTrue(st.uncertain)
    // The same in one go is certain.
    val sure = ConversationAggregator.evaluateThread(
      listOf(msg(1, "Kino am 4ten?", t), msg(2, "ja", t.plusMinutes(1)), msg(2, "Marktplatz, 14 Uhr", t.plusMinutes(3))), t.plusMinutes(3), s,
    )
    assertFalse(sure.uncertain)
  }

  @Test fun andereGruppeIstEigenerFaden() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    add("Person2", "Kino am 4ten?", t, group = "A")
    assertEquals(1, add("Person3", "um 20 Uhr", t.plusMinutes(1), group = "B").messageCount)
  }

  @Test fun spaetereUhrzeitKorrigiert() {
    val t = LocalDateTime.of(2026, 11, 30, 10, 0)
    add("Person2", "Kino am 4ten um 14 Uhr?", t)
    val st = add("Person3", "lieber 15 Uhr", t.plusMinutes(1))
    assertEquals(LocalTime.of(15, 0), st.time)
  }

  @Test fun kinoAmPlatzGewichtung() {
    // A cinema visited a few times 1 km away beats an unknown one at 200 m, but not one there that was visited too.
    val visited1km = PlaceRecall.nearStreetScore(visits = 4, metersToStreet = 1_000.0, metersToHome = 3_000.0)
    val unknown200m = PlaceRecall.nearStreetScore(visits = 0, metersToStreet = 200.0, metersToHome = 3_000.0)
    val visited200m = PlaceRecall.nearStreetScore(visits = 2, metersToStreet = 200.0, metersToHome = 3_000.0)
    assertTrue(visited1km > unknown200m)
    assertTrue(visited200m > visited1km)
    // Far from home costs: the same cinema 30 km away scores lower.
    assertTrue(PlaceRecall.nearStreetScore(0, 200.0, 30_000.0) < unknown200m)
    assertTrue(PlaceRecall.isBareStreet("Marktplatz"))
  }
}
