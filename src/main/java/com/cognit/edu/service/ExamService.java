package com.cognit.edu.service;

import com.cognit.edu.domain.Assessment;
import com.cognit.edu.domain.Exam;
import com.cognit.edu.domain.ExamAnswer;
import com.cognit.edu.domain.ExamQuestion;
import com.cognit.edu.domain.Student;
import com.cognit.edu.domain.Teacher;
import com.cognit.edu.domain.dto.ExamDtos.AnswerGrid;
import com.cognit.edu.domain.dto.ExamDtos.CreateExamRequest;
import com.cognit.edu.domain.dto.ExamDtos.DescriptorPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamPerformance;
import com.cognit.edu.domain.dto.ExamDtos.ExamResponse;
import com.cognit.edu.domain.dto.ExamDtos.ExamSummary;
import com.cognit.edu.domain.dto.ExamDtos.QuestionInput;
import com.cognit.edu.domain.dto.ExamDtos.QuestionPerformance;
import com.cognit.edu.domain.dto.ExamDtos.QuestionResponse;
import com.cognit.edu.domain.dto.ExamDtos.SaveAnswersRequest;
import com.cognit.edu.domain.dto.ExamDtos.StudentAnswers;
import com.cognit.edu.domain.dto.ExamDtos.StudentAnswersInput;
import com.cognit.edu.domain.repository.AssessmentRepository;
import com.cognit.edu.domain.repository.ExamAnswerRepository;
import com.cognit.edu.domain.repository.ExamRepository;
import com.cognit.edu.domain.repository.StudentRepository;
import com.cognit.edu.service.BnccCatalogService.Descriptor;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ExamService {

    static final BigDecimal MAX_SCORE = BigDecimal.TEN;
    private static final List<String> OPTIONS = List.of("A", "B", "C", "D", "E");

    private final TeacherAssignmentService assignments;
    private final ExamRepository examRepository;
    private final ExamAnswerRepository answerRepository;
    private final AssessmentRepository assessmentRepository;
    private final StudentRepository studentRepository;
    private final BnccCatalogService catalog;
    private final AcademicYearService academicYears;
    private final Clock clock;

    public ExamService(
            TeacherAssignmentService assignments,
            ExamRepository examRepository,
            ExamAnswerRepository answerRepository,
            AssessmentRepository assessmentRepository,
            StudentRepository studentRepository,
            BnccCatalogService catalog,
            AcademicYearService academicYears,
            Clock clock) {
        this.assignments = assignments;
        this.examRepository = examRepository;
        this.answerRepository = answerRepository;
        this.assessmentRepository = assessmentRepository;
        this.studentRepository = studentRepository;
        this.catalog = catalog;
        this.academicYears = academicYears;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ExamSummary> list(String email, UUID classId, UUID subjectId) {
        assignments.findAssignment(email, classId, subjectId);
        return examRepository.findBySchoolClassIdAndSubjectIdOrderByAppliedOnDescCreatedAtDesc(classId, subjectId)
                .stream()
                .map(exam -> new ExamSummary(
                        exam.getId(), exam.getTitle(), exam.getAppliedOn(), exam.getQuestions().size(),
                        gradedStudentIds(answerRepository.findByQuestionExamId(exam.getId())).size()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ExamResponse get(String email, UUID examId) {
        return toResponse(loadOwned(email, examId));
    }

    public ExamResponse create(String email, CreateExamRequest request) {
        Teacher teacher = assignments.findAssignment(email, request.classId(), request.subjectId());
        if (request.appliedOn().isAfter(LocalDate.now(clock))) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The exam date cannot be in the future");
        }
        academicYears.active(teacher.getSchoolClass().getSchool().getId()).ifPresent(year -> {
            if (request.appliedOn().isBefore(year.getStartDate()) || request.appliedOn().isAfter(year.getEndDate())) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "The exam date is outside the active academic year");
            }
        });
        Exam exam = new Exam();
        exam.setTitle(request.title().trim());
        exam.setDescription(blankToNull(request.description()));
        exam.setAppliedOn(request.appliedOn());
        exam.setMaxScore(MAX_SCORE);
        exam.setSchoolClass(teacher.getSchoolClass());
        exam.setSubject(teacher.getSpecialization());
        exam.setTeacher(teacher);
        exam.setCreatedAt(Instant.now(clock));
        int position = 1;
        for (QuestionInput input : request.questions()) {
            ExamQuestion question = new ExamQuestion();
            question.setExam(exam);
            question.setPosition(position++);
            question.setDescriptorCode(input.descriptorCode());
            question.setCorrectOption(input.correctOption());
            question.setStatement(blankToNull(input.statement()));
            exam.getQuestions().add(question);
        }
        return toResponse(examRepository.save(exam));
    }

    public void delete(String email, UUID examId) {
        Exam exam = loadOwned(email, examId);
        examRepository.delete(exam);
    }

    @Transactional(readOnly = true)
    public AnswerGrid answers(String email, UUID examId) {
        Exam exam = loadOwned(email, examId);
        List<ExamAnswer> answers = answerRepository.findByQuestionExamId(examId);
        Map<UUID, Map<UUID, String>> byStudent = new HashMap<>();
        answers.forEach(answer -> byStudent
                .computeIfAbsent(answer.getStudent().getId(), key -> new HashMap<>())
                .put(answer.getQuestion().getId(), answer.getChosenOption()));
        List<StudentAnswers> students = studentsOf(exam).stream()
                .map(student -> {
                    Map<UUID, String> chosen = byStudent.getOrDefault(student.getId(), Map.of());
                    List<String> row = exam.getQuestions().stream().map(q -> chosen.get(q.getId())).toList();
                    return new StudentAnswers(
                            student.getId(), student.getName(), student.getRegistrationNumber(), row,
                            chosen.isEmpty() ? null : score(exam, chosen));
                })
                .toList();
        return new AnswerGrid(examId, exam.getQuestions().size(), minAverageOf(exam), students);
    }

    private double minAverageOf(Exam exam) {
        return academicYears.active(exam.getSchoolClass().getSchool().getId())
                .map(year -> year.getMinAverage().doubleValue())
                .orElse(AcademicRules.DEFAULT_MIN_AVERAGE);
    }

    public AnswerGrid saveAnswers(String email, UUID examId, SaveAnswersRequest request) {
        Exam exam = loadOwned(email, examId);
        int questionCount = exam.getQuestions().size();
        Map<UUID, Student> classStudents = new HashMap<>();
        studentsOf(exam).forEach(student -> classStudents.put(student.getId(), student));

        Set<UUID> seen = new HashSet<>();
        for (StudentAnswersInput input : request.students()) {
            if (!classStudents.containsKey(input.studentId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Student does not belong to the class");
            }
            if (!seen.add(input.studentId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate student in the request");
            }
            if (input.answers().size() != questionCount) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Each student needs exactly " + questionCount + " answers");
            }
        }

        Map<String, ExamAnswer> existing = new HashMap<>();
        answerRepository.findByQuestionExamId(examId).forEach(
                answer -> existing.put(key(answer.getQuestion().getId(), answer.getStudent().getId()), answer));
        Map<UUID, Assessment> assessments = new HashMap<>();
        assessmentRepository.findByExamId(examId).forEach(a -> assessments.put(a.getStudent().getId(), a));

        for (StudentAnswersInput input : request.students()) {
            Student student = classStudents.get(input.studentId());
            Map<UUID, String> chosen = new HashMap<>();
            for (int i = 0; i < questionCount; i++) {
                ExamQuestion question = exam.getQuestions().get(i);
                String option = normalize(input.answers().get(i));
                ExamAnswer current = existing.get(key(question.getId(), student.getId()));
                if (option == null) {
                    if (current != null) {
                        answerRepository.delete(current);
                    }
                    continue;
                }
                chosen.put(question.getId(), option);
                if (current == null) {
                    current = new ExamAnswer();
                    current.setQuestion(question);
                    current.setStudent(student);
                }
                current.setChosenOption(option);
                answerRepository.save(current);
            }
            Assessment assessment = assessments.get(student.getId());
            if (chosen.isEmpty()) {
                if (assessment != null) {
                    assessmentRepository.delete(assessment);
                }
                continue;
            }
            if (assessment == null) {
                assessment = new Assessment();
                assessment.setExam(exam);
                assessment.setStudent(student);
                assessment.setSchoolClass(exam.getSchoolClass());
            }
            assessment.setTitle(exam.getTitle());
            assessment.setDescription(exam.getDescription());
            assessment.setAppliedOn(exam.getAppliedOn());
            assessment.setMaxScore(exam.getMaxScore());
            assessment.setScore(score(exam, chosen));
            assessmentRepository.save(assessment);
        }
        answerRepository.flush();
        return answers(email, examId);
    }

    @Transactional(readOnly = true)
    public ExamPerformance performance(String email, UUID examId) {
        Exam exam = loadOwned(email, examId);
        List<ExamAnswer> answers = answerRepository.findByQuestionExamId(examId);
        Set<UUID> graded = gradedStudentIds(answers);
        Map<UUID, Map<UUID, String>> byQuestion = new HashMap<>();
        answers.forEach(answer -> byQuestion
                .computeIfAbsent(answer.getQuestion().getId(), key -> new HashMap<>())
                .put(answer.getStudent().getId(), answer.getChosenOption()));

        List<QuestionPerformance> questions = new ArrayList<>();
        Map<String, int[]> descriptorTotals = new TreeMap<>();
        for (ExamQuestion question : exam.getQuestions()) {
            Map<UUID, String> chosen = byQuestion.getOrDefault(question.getId(), Map.of());
            Map<String, Integer> counts = new LinkedHashMap<>();
            OPTIONS.forEach(option -> counts.put(option, 0));
            chosen.values().forEach(option -> counts.merge(option, 1, Integer::sum));
            int correct = counts.get(question.getCorrectOption());
            questions.add(new QuestionPerformance(
                    question.getPosition(), question.getDescriptorCode(), question.getCorrectOption(),
                    correct, graded.size(), percentage(correct, graded.size()), counts));
            int[] totals = descriptorTotals.computeIfAbsent(question.getDescriptorCode(), key -> new int[3]);
            totals[0]++;
            totals[1] += correct;
            totals[2] += graded.size();
        }

        Map<String, Descriptor> descriptions = catalog.describe(descriptorTotals.keySet());
        List<DescriptorPerformance> descriptors = descriptorTotals.entrySet().stream()
                .map(entry -> new DescriptorPerformance(
                        entry.getKey(),
                        descriptions.containsKey(entry.getKey()) ? descriptions.get(entry.getKey()).description() : null,
                        entry.getValue()[0], entry.getValue()[1], entry.getValue()[2],
                        percentage(entry.getValue()[1], entry.getValue()[2])))
                .sorted(Comparator.comparingDouble(DescriptorPerformance::mastery))
                .toList();

        double average = 0;
        if (!graded.isEmpty()) {
            List<Assessment> assessments = assessmentRepository.findByExamId(examId);
            average = assessments.stream()
                    .mapToDouble(a -> a.getScore().doubleValue() * 100.0 / a.getMaxScore().doubleValue())
                    .average().orElse(0);
        }
        return new ExamPerformance(
                examId, exam.getTitle(), graded.size(), Math.round(average * 10) / 10.0, descriptors, questions);
    }

    private Exam loadOwned(String email, UUID examId) {
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exam not found"));
        assignments.findAssignment(email, exam.getSchoolClass().getId(), exam.getSubject().getId());
        return exam;
    }

    private List<Student> studentsOf(Exam exam) {
        return studentRepository.findBySchoolClassId(exam.getSchoolClass().getId()).stream()
                .sorted(Comparator.comparing(Student::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private ExamResponse toResponse(Exam exam) {
        Map<String, Descriptor> descriptions = catalog.describe(
                exam.getQuestions().stream().map(ExamQuestion::getDescriptorCode).distinct().toList());
        List<QuestionResponse> questions = exam.getQuestions().stream()
                .map(q -> new QuestionResponse(
                        q.getId(), q.getPosition(), q.getDescriptorCode(),
                        descriptions.containsKey(q.getDescriptorCode())
                                ? descriptions.get(q.getDescriptorCode()).description() : null,
                        q.getCorrectOption(), q.getStatement()))
                .toList();
        return new ExamResponse(
                exam.getId(), exam.getSchoolClass().getId(), exam.getSubject().getId(), exam.getTitle(),
                exam.getDescription(), exam.getAppliedOn(), exam.getMaxScore(),
                answerRepository.existsByQuestionExamId(exam.getId()), questions);
    }

    private BigDecimal score(Exam exam, Map<UUID, String> chosen) {
        long hits = exam.getQuestions().stream()
                .filter(q -> q.getCorrectOption().equals(chosen.get(q.getId())))
                .count();
        return exam.getMaxScore().multiply(BigDecimal.valueOf(hits))
                .divide(BigDecimal.valueOf(exam.getQuestions().size()), 2, RoundingMode.HALF_UP);
    }

    private static Set<UUID> gradedStudentIds(List<ExamAnswer> answers) {
        Set<UUID> ids = new HashSet<>();
        answers.forEach(answer -> ids.add(answer.getStudent().getId()));
        return ids;
    }

    private static double percentage(int part, int total) {
        return total == 0 ? 0 : Math.round(part * 1000.0 / total) / 10.0;
    }

    private static String key(UUID questionId, UUID studentId) {
        return questionId + ":" + studentId;
    }

    private static String normalize(String option) {
        return option == null || option.isBlank() ? null : option.trim().toUpperCase();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
