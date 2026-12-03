package com.cognit.edu.service;

import com.cognit.edu.domain.School;
import com.cognit.edu.domain.SchoolCalendarDay;
import com.cognit.edu.domain.SchoolCalendarYear;
import com.cognit.edu.domain.dto.CalendarDtos.CalendarDayRequest;
import com.cognit.edu.domain.dto.CalendarDtos.CalendarDayResponse;
import com.cognit.edu.domain.repository.SchoolCalendarDayRepository;
import com.cognit.edu.domain.repository.SchoolCalendarYearRepository;
import com.cognit.edu.domain.repository.SchoolRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class SchoolCalendarService {

    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final SchoolCalendarDayRepository dayRepository;
    private final SchoolCalendarYearRepository yearRepository;
    private final SchoolRepository schoolRepository;

    public SchoolCalendarService(
            SchoolCalendarDayRepository dayRepository,
            SchoolCalendarYearRepository yearRepository,
            SchoolRepository schoolRepository) {
        this.dayRepository = dayRepository;
        this.yearRepository = yearRepository;
        this.schoolRepository = schoolRepository;
    }

    public List<CalendarDayResponse> list(UUID schoolId, int year) {
        validateYear(year);
        School school = getSchool(schoolId);
        ensureNationalHolidays(school, year);
        return dayRepository
                .findBySchoolIdAndDayBetweenOrderByDay(schoolId, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
                .stream().map(CalendarDayResponse::from).toList();
    }

    public CalendarDayResponse upsert(UUID schoolId, LocalDate date, CalendarDayRequest request) {
        validateYear(date.getYear());
        if (BrazilianHolidays.isWeekend(date)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Weekends are not school days already");
        }
        School school = getSchool(schoolId);
        ensureNationalHolidays(school, date.getYear());
        SchoolCalendarDay day = dayRepository.findBySchoolIdAndDay(schoolId, date).orElseGet(() -> {
            SchoolCalendarDay created = new SchoolCalendarDay();
            created.setSchool(school);
            created.setDay(date);
            return created;
        });
        day.setKind(request.kind());
        day.setDescription(request.description().trim());
        return CalendarDayResponse.from(dayRepository.save(day));
    }

    public void delete(UUID schoolId, LocalDate date) {
        validateYear(date.getYear());
        School school = getSchool(schoolId);
        ensureNationalHolidays(school, date.getYear());
        SchoolCalendarDay day = dayRepository.findBySchoolIdAndDay(schoolId, date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Calendar day not found"));
        dayRepository.delete(day);
    }

    /** Reason why the date is not a school day, or empty when classes happen. */
    public Optional<String> nonSchoolReason(UUID schoolId, LocalDate date) {
        if (BrazilianHolidays.isWeekend(date)) {
            return Optional.of("Fim de semana");
        }
        ensureNationalHolidays(getSchool(schoolId), date.getYear());
        return dayRepository.findBySchoolIdAndDay(schoolId, date).map(SchoolCalendarDay::getDescription);
    }

    private void ensureNationalHolidays(School school, int year) {
        if (yearRepository.existsBySchoolIdAndCalendarYear(school.getId(), year)) {
            return;
        }
        for (BrazilianHolidays.Holiday holiday : BrazilianHolidays.forYear(year)) {
            if (dayRepository.findBySchoolIdAndDay(school.getId(), holiday.date()).isEmpty()) {
                SchoolCalendarDay day = new SchoolCalendarDay();
                day.setSchool(school);
                day.setDay(holiday.date());
                day.setKind(holiday.kind());
                day.setDescription(holiday.description());
                dayRepository.save(day);
            }
        }
        SchoolCalendarYear marker = new SchoolCalendarYear();
        marker.setSchool(school);
        marker.setCalendarYear(year);
        yearRepository.save(marker);
    }

    private School getSchool(UUID schoolId) {
        return schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found"));
    }

    private static void validateYear(int year) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid year");
        }
    }
}
