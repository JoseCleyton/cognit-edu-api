package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.SchoolCalendarYear;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SchoolCalendarYearRepository extends JpaRepository<SchoolCalendarYear, UUID> {

    boolean existsBySchoolIdAndCalendarYear(UUID schoolId, int calendarYear);
}
