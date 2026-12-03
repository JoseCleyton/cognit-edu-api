package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.Student;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentRepository extends JpaRepository<Student, UUID> {

    Optional<Student> findByRegistrationNumber(String registrationNumber);

    boolean existsByRegistrationNumber(String registrationNumber);

    List<Student> findBySchoolClassId(UUID classId);

    boolean existsBySchoolClassId(UUID classId);

    boolean existsBySchoolClassSchoolId(UUID schoolId);
}
