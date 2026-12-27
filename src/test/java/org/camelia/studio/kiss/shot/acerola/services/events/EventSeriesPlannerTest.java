package org.camelia.studio.kiss.shot.acerola.services.events;

import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesPlanner.Request;
import org.camelia.studio.kiss.shot.acerola.services.events.EventSeriesPlanner.Session;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSeriesPlannerTest {
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Instant NOW = Instant.parse("2026-12-27T12:00:00Z");

    @Test
    void eachSessionContinuesTheNumbering() {
        List<Session> sessions = plan("Frieren", List.of(5, 4, 1), "10/01/2027", "", "");

        assertEquals(
                List.of("Frieren | Ép. 01 à 05", "Frieren | Ép. 06 à 09", "Frieren | Ép. 10"),
                sessions.stream().map(Session::name).toList());
        assertEquals(Instant.parse("2027-01-10T21:00:00Z"), sessions.getFirst().start());
        assertEquals(Instant.parse("2027-01-10T23:00:00Z"), sessions.getFirst().end());
        assertEquals(Instant.parse("2027-01-24T21:00:00Z"), sessions.getLast().start());
    }

    @Test
    void longSeriesUseAsManyDigitsAsNeeded() {
        assertEquals("Ép. 001 à 099", plan("A", List.of(99, 1), "10/01", "", "").getFirst().parts());
    }

    @Test
    void theLocalTimeSurvivesTheClockChange() {
        List<Session> sessions = plan("A", List.of(1, 1), "21/03/2027", "", "");

        // Passage à l'heure d'été le 28 mars 2027 : 22 h à Paris vaut 21 h UTC avant, 20 h après.
        assertEquals(Instant.parse("2027-03-21T21:00:00Z"), sessions.getFirst().start());
        assertEquals(Instant.parse("2027-03-28T20:00:00Z"), sessions.getLast().start());
    }

    @ParameterizedTest
    @CsvSource({
            "27/12, 2026-12-27T21:00:00Z",
            "26/12, 2027-12-26T21:00:00Z",
            "1/2, 2027-02-01T21:00:00Z",
            "29/02, 2028-02-29T21:00:00Z"
    })
    void aDateWithoutYearIsTheNextOne(String date, Instant expected) {
        assertEquals(expected, plan("A", List.of(1), date, "", "").getFirst().start());
    }

    @ParameterizedTest
    @ValueSource(strings = {"26/12/2026", "31/02", "30/02/2027", "2027-01-10", "demain", "", "10/01/2040"})
    void anUnusableDateIsRefused(String date) {
        assertThrows(IllegalArgumentException.class, () -> plan("A", List.of(1), date, "", ""));
    }

    @Test
    void theKeywordEndsTheDescription() {
        assertEquals("Résumé\n\n#camelianime", plan("A", List.of(1), "10/01", " Résumé ", "#camelianime")
                .getFirst().description());
        assertEquals("#camelianime", plan("A", List.of(1), "10/01", "", "#camelianime").getFirst().description());
        assertEquals("", plan("A", List.of(1), "10/01", "", "").getFirst().description());
    }

    @Test
    void discordLengthLimitsIncludeTheGeneratedText() {
        assertThrows(IllegalArgumentException.class, () -> plan("A".repeat(95), List.of(1), "10/01", "", ""));
        assertThrows(IllegalArgumentException.class, () -> plan("A", List.of(1), "10/01", "d".repeat(995), "motcle"));
        assertEquals(1000, plan("A", List.of(1), "10/01", "d".repeat(992), "motcle")
                .getFirst().description().length());
    }

    @ParameterizedTest
    @ValueSource(strings = {"5, 4, 4", "5,4,4", "5 4 4", " 5;4 + 4 "})
    void partsAcceptTheUsualSeparators(String input) {
        assertEquals(List.of(5, 4, 4), EventSeriesPlanner.parseParts(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "5, 0", "5, -4", "cinq", "5,,4", "1000", "99999999999"})
    void unusablePartsAreRefused(String input) {
        assertThrows(IllegalArgumentException.class, () -> EventSeriesPlanner.parseParts(input));
    }

    @Test
    void aSeriesHasALimitedNumberOfSessions() {
        assertEquals(25, EventSeriesPlanner.parseParts(String.join(",", Collections.nCopies(25, "1"))).size());
        assertThrows(IllegalArgumentException.class, () ->
                EventSeriesPlanner.parseParts(String.join(",", Collections.nCopies(26, "1"))));
    }

    @ParameterizedTest
    @CsvSource({"21:30, 21:30", "21h30, 21:30", "21h, 21:00", "9, 09:00"})
    void timesAcceptTheUsualForms(String input, LocalTime expected) {
        assertEquals(expected, EventSeriesPlanner.parseTime(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"24:00", "12:60", "", "soir", "21:3"})
    void unusableTimesAreRefused(String input) {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> EventSeriesPlanner.parseTime(input))
                .getMessage().contains("22h"));
    }

    private static List<Session> plan(
            String title,
            List<Integer> parts,
            String date,
            String description,
            String keyword
    ) {
        return EventSeriesPlanner.plan(new Request(
                title, parts, date, LocalTime.of(22, 0), PARIS, 7, Duration.ofHours(2), "Ép.", description, keyword), NOW);
    }
}
