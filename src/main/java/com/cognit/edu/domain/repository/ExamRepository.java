package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.Exam;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamRepository extends JpaRepository<Exam, UUID> {

    List<Exam> findBySchoolClassIdAndSubjectIdOrderByAppliedOnDescCreatedAtDesc(UUID classId, UUID subjectId);

    boolean existsBySchoolClassId(UUID classId);

    boolean existsBySubjectId(UUID subjectId);

    boolean existsByTeacherId(UUID teacherId);
}
