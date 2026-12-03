package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.AcademicYear;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AcademicYearRepository extends JpaRepository<AcademicYear, UUID> {

    List<AcademicYear> findBySchoolIdOrderByYearDesc(UUID schoolId);

    Optional<AcademicYear> findBySchoolIdAndActiveTrue(UUID schoolId);

    boolean existsBySchoolIdAndYear(UUID schoolId, int year);
}
