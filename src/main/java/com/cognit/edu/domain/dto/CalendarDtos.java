package com.cognit.edu.domain.dto;

import com.cognit.edu.domain.SchoolCalendarDay;
import com.cognit.edu.domain.SchoolCalendarDay.Kind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public final class CalendarDtos {

    private CalendarDtos() {
    }

    public record CalendarDayRequest(@NotNull Kind kind, @NotBlank @Size(max = 200) String description) {
    }

    public record CalendarDayResponse(LocalDate date, Kind kind, String description) {

        public static CalendarDayResponse from(SchoolCalendarDay day) {
            return new CalendarDayResponse(day.getDay(), day.getKind(), day.getDescription());
        }
    }
}
