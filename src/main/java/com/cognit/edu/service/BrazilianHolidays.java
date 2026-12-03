package com.cognit.edu.service;

import com.cognit.edu.domain.SchoolCalendarDay.Kind;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Brazilian national holidays, including the ones derived from Easter. */
public final class BrazilianHolidays {

    public record Holiday(LocalDate date, Kind kind, String description) {
    }

    private BrazilianHolidays() {
    }

    public static List<Holiday> forYear(int year) {
        LocalDate easter = easter(year);
        List<Holiday> all = new ArrayList<>(List.of(
                new Holiday(LocalDate.of(year, 1, 1), Kind.NATIONAL_HOLIDAY, "Confraternização Universal"),
                new Holiday(easter.minusDays(48), Kind.OPTIONAL_HOLIDAY, "Carnaval (segunda-feira)"),
                new Holiday(easter.minusDays(47), Kind.OPTIONAL_HOLIDAY, "Carnaval (terça-feira)"),
                new Holiday(easter.minusDays(2), Kind.NATIONAL_HOLIDAY, "Sexta-feira Santa"),
                new Holiday(LocalDate.of(year, 4, 21), Kind.NATIONAL_HOLIDAY, "Tiradentes"),
                new Holiday(LocalDate.of(year, 5, 1), Kind.NATIONAL_HOLIDAY, "Dia do Trabalho"),
                new Holiday(easter.plusDays(60), Kind.OPTIONAL_HOLIDAY, "Corpus Christi"),
                new Holiday(LocalDate.of(year, 9, 7), Kind.NATIONAL_HOLIDAY, "Independência do Brasil"),
                new Holiday(LocalDate.of(year, 10, 12), Kind.NATIONAL_HOLIDAY, "Nossa Senhora Aparecida"),
                new Holiday(LocalDate.of(year, 11, 2), Kind.NATIONAL_HOLIDAY, "Finados"),
                new Holiday(LocalDate.of(year, 11, 15), Kind.NATIONAL_HOLIDAY, "Proclamação da República"),
                new Holiday(LocalDate.of(year, 12, 25), Kind.NATIONAL_HOLIDAY, "Natal")));
        if (year >= 2024) {
            all.add(new Holiday(LocalDate.of(year, 11, 20), Kind.NATIONAL_HOLIDAY, "Dia da Consciência Negra"));
        }
        return all.stream().filter(holiday -> !isWeekend(holiday.date())).toList();
    }

    public static boolean isWeekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    // Anonymous Gregorian algorithm (Meeus/Jones/Butcher).
    static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(year, month, day);
    }
}
