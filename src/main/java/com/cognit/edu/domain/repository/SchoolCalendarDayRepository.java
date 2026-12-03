package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.SchoolCalendarDay;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SchoolCalendarDayRepository extends JpaRepository<SchoolCalendarDay, UUID> {

    List<SchoolCalendarDay> findBySchoolIdAndDayBetweenOrderByDay(UUID schoolId, LocalDate from, LocalDate to);

    Optional<SchoolCalendarDay> findBySchoolIdAndDay(UUID schoolId, LocalDate day);
}
