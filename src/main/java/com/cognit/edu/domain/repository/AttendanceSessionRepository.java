package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.AttendanceSession;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, UUID> {

    Optional<AttendanceSession> findBySchoolClassIdAndSubjectIdAndSessionDateAndLessonNumber(
            UUID classId, UUID subjectId, LocalDate sessionDate, int lessonNumber);
}
