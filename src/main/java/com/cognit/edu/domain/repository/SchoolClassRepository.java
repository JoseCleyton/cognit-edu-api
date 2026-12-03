package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.SchoolClass;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SchoolClassRepository extends JpaRepository<SchoolClass, UUID> {

    List<SchoolClass> findBySchoolId(UUID schoolId);

    boolean existsBySchoolId(UUID schoolId);

    List<SchoolClass> findBySchoolIdAndAcademicYear(UUID schoolId, int academicYear);

    boolean existsBySchoolIdAndNameIgnoreCaseAndAcademicYear(UUID schoolId, String name, int academicYear);

    boolean existsBySchoolIdAndNameIgnoreCaseAndAcademicYearAndIdNot(
            UUID schoolId, String name, int academicYear, UUID id);
}
