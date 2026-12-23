package io.github.first_uninteresting_username.ahoy

import io.github.first_uninteresting_username.ahoy.logic.CallKind
import io.github.first_uninteresting_username.ahoy.logic.LoggedCall
import io.github.first_uninteresting_username.ahoy.logic.ScreenAction
import io.github.first_uninteresting_username.ahoy.logic.ScreeningRules
import io.github.first_uninteresting_username.ahoy.logic.T9
import io.github.first_uninteresting_username.ahoy.logic.VCard
import io.github.first_uninteresting_username.ahoy.logic.groupCalls
import io.github.first_uninteresting_username.ahoy.logic.matchesSearch
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class T9Test {
    @Test fun matchesWordStarts() {
        assertEquals(0..2, T9.match("Ann Mason", "266"))
        assertEquals(4..6, T9.match("Ann Mason", "627"))
        assertNull(T9.match("Ann Mason", "766"))
    }

    @Test fun runsAcrossWords() = assertEquals(0..5, T9.match("Ann Mason", "26662"))

    @Test fun ignoresDiacritics() {
        assertEquals(0..5, T9.match("Łukasz", "585279"))
        assertEquals(0..2, T9.match("Żółw", "965"))
    }

    @Test fun rejectsSymbolsAndEmpty() {
        assertNull(T9.match("Ann", ""))
        assertNull(T9.match("Ann", "*2"))
    }
}

class SearchTest {
    @Test fun wordsInAnyOrder() {
        assertTrue(matchesSearch("kow jan", "Jan Kowalski", emptyList()))
        assertTrue(matchesSearch("lukasz", "Łukasz Nowak", emptyList()))
        assertFalse(matchesSearch("walski", "Jan Kowalski", emptyList()))
    }

    @Test fun numbersIgnoreFormatting() {
        assertTrue(matchesSearch("555 12", "Jan", listOf("+48 600-555-123")))
        assertFalse(matchesSearch("a55", "Jan", listOf("55")))
    }
}

class CallGroupsTest {
    private fun call(id: Long, number: String, time: Long) =
        LoggedCall(id, number, null, CallKind.INCOMING, time, 0)

    @Test fun groupsNeighboursWithinADay() {
        val day = 86_400_000L
        val groups = groupCalls(
            listOf(
                call(5, "+48600555123", 2 * day + 3),
                call(4, "600 555 123", 2 * day + 2),
                call(3, "111222333", 2 * day + 1),
                call(2, "600555123", 2 * day),
                call(1, "600555123", 2 * day - 1),
            ),
            ZoneOffset.UTC,
        )
        assertEquals(listOf(listOf(5L, 4L), listOf(3L), listOf(2L), listOf(1L)), groups.map { g -> g.calls.map { it.id } })
    }
}

class ScreeningTest {
    private val rules = ScreeningRules(unknown = ScreenAction.SILENCE, hidden = ScreenAction.DECLINE)

    @Test fun appliesRules() {
        assertEquals(ScreenAction.SILENCE, rules.decide("123", isContact = false, recentEmergency = false))
        assertEquals(ScreenAction.DECLINE, rules.decide(null, isContact = false, recentEmergency = false))
        assertEquals(ScreenAction.ALLOW, rules.decide("123", isContact = true, recentEmergency = false))
    }

    @Test fun failsOpen() {
        assertEquals(ScreenAction.ALLOW, rules.decide("123", isContact = null, recentEmergency = false))
        assertEquals(ScreenAction.ALLOW, rules.decide(null, isContact = null, recentEmergency = true))
        assertEquals(ScreenAction.ALLOW, rules.decide("123", isContact = false, recentEmergency = true))
    }
}

class VCardTest {
    private fun one(vararg lines: String) =
        VCard.parse(lines.joinToString("\r\n", "BEGIN:VCARD\r\n", "\r\nEND:VCARD\r\n")).single()

    @Test fun version3() {
        val c = one(
            "VERSION:3.0", "N:Kowalski;Jan;Maria;Dr.;", "FN:Dr. Jan Kowalski",
            "item1.TEL;TYPE=CELL,PREF:+48 600 555 123", "EMAIL;TYPE=\"home\":jan@example.org",
            "ORG:Stocznia\\; Gdańsk;Dział", "NOTE:line one\\nline", "  two", "BDAY:19900102",
        )
        assertEquals(listOf("Kowalski", "Jan", "Maria", "Dr."), listOf(c.family, c.given, c.middle, c.prefix))
        assertEquals("+48 600 555 123", c.phones.single().value)
        assertEquals(setOf("CELL", "PREF"), c.phones.single().types)
        assertEquals("Stocznia; Gdańsk, Dział", c.organization)
        assertEquals("line one\nline two", c.note)
        assertEquals("1990-01-02", c.birthday)
    }

    @Test fun version21QuotedPrintable() {
        val c = one(
            "VERSION:2.1", "N;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=C5=81=C4=85cki;=", "Ewa;;;",
            "TEL;CELL;PREF:600555123", "PHOTO;ENCODING=BASE64;JPEG:AQID", " BAU=", "",
        )
        assertEquals("Łącki", c.family)
        assertEquals("Ewa", c.given)
        assertTrue("CELL" in c.phones.single().types)
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5), c.photo)
    }

    @Test fun version4() {
        val c = one("VERSION:4.0", "FN:Ada", "TEL;VALUE=uri;TYPE=\"voice,home\":tel:+1-555-0100", "BDAY:--0412", "PHOTO:data:image/png;base64,AQI=")
        assertEquals("+1-555-0100", c.phones.single().value)
        assertEquals(setOf("VOICE", "HOME"), c.phones.single().types)
        assertEquals("--04-12", c.birthday)
        assertContentEquals(byteArrayOf(1, 2), c.photo)
    }

    @Test fun skipsEmptyAndTruncatedCards() {
        assertEquals(0, VCard.parse("BEGIN:VCARD\nVERSION:3.0\nEND:VCARD\nBEGIN:VCARD\nFN:Cut off").size)
    }
}
