package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.ExamAnswer;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamAnswerRepository extends JpaRepository<ExamAnswer, UUID> {

    List<ExamAnswer> findByQuestionExamId(UUID examId);

    boolean existsByQuestionExamId(UUID examId);
}
