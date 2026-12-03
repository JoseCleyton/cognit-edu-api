package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.Teacher;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeacherRepository extends JpaRepository<Teacher, UUID> {

    boolean existsBySchoolId(UUID schoolId);

    java.util.List<Teacher> findByEmailIgnoreCase(String email);

    boolean existsBySpecializationId(UUID subjectId);

    boolean existsBySchoolClassId(UUID classId);

    boolean existsBySchoolClassIdAndSpecializationId(UUID classId, UUID subjectId);

    boolean existsBySchoolClassIdAndSpecializationIdAndIdNot(UUID classId, UUID subjectId, UUID id);
}
