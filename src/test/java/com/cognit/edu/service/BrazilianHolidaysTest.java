package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BrazilianHolidaysTest {

    @Test
    void computesEasterBasedHolidays() {
        assertEquals(LocalDate.of(2026, 4, 5), BrazilianHolidays.easter(2026));
        assertEquals(LocalDate.of(2025, 4, 20), BrazilianHolidays.easter(2025));

        List<LocalDate> dates = BrazilianHolidays.forYear(2026).stream().map(h -> h.date()).toList();
        assertTrue(dates.contains(LocalDate.of(2026, 2, 16)));
        assertTrue(dates.contains(LocalDate.of(2026, 2, 17)));
        assertTrue(dates.contains(LocalDate.of(2026, 4, 3)));
        assertTrue(dates.contains(LocalDate.of(2026, 6, 4)));
    }

    @Test
    void skipsWeekendsAndOnlyIncludesConscienceDayFrom2024() {
        // 2026-11-15 is a Sunday.
        assertFalse(BrazilianHolidays.forYear(2026).stream().anyMatch(h -> h.date().equals(LocalDate.of(2026, 11, 15))));
        assertTrue(BrazilianHolidays.forYear(2026).stream().anyMatch(h -> h.date().equals(LocalDate.of(2026, 11, 20))));
        assertFalse(BrazilianHolidays.forYear(2023).stream().anyMatch(h -> h.date().equals(LocalDate.of(2023, 11, 20))));
    }
}
