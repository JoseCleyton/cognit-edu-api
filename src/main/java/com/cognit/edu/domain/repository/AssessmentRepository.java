package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.Assessment;
import com.cognit.edu.domain.dto.GradeSummary;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssessmentRepository extends JpaRepository<Assessment, UUID> {

    @Query("""
            select new com.cognit.edu.domain.dto.GradeSummary(
                a.title, count(a), avg(a.score * 100.0 / a.maxScore))
            from Assessment a
            where a.schoolClass.id = :classId
            group by a.title
            order by avg(a.score * 100.0 / a.maxScore) asc
            """)
    List<GradeSummary> summarizeByClass(@Param("classId") UUID classId);

    boolean existsBySchoolClassId(UUID classId);

    List<Assessment> findByStudentId(UUID studentId);

    List<Assessment> findBySchoolClassId(UUID classId);

    List<Assessment> findByExamId(UUID examId);
}
