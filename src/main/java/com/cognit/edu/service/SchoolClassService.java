package com.cognit.edu.service;

import com.cognit.edu.domain.School;
import com.cognit.edu.domain.SchoolClass;
import com.cognit.edu.domain.dto.SchoolClassRequest;
import com.cognit.edu.domain.dto.SchoolClassResponse;
import com.cognit.edu.domain.repository.AssessmentRepository;
import com.cognit.edu.domain.repository.ExamRepository;
import com.cognit.edu.domain.repository.SchoolClassRepository;
import com.cognit.edu.domain.repository.SchoolRepository;
import com.cognit.edu.domain.repository.StudentRepository;
import com.cognit.edu.domain.repository.TeacherRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class SchoolClassService {

    private final SchoolClassRepository repository;
    private final SchoolRepository schoolRepository;
    private final TeacherRepository teacherRepository;
    private final StudentRepository studentRepository;
    private final AssessmentRepository assessmentRepository;
    private final ExamRepository examRepository;

    public SchoolClassService(SchoolClassRepository repository, SchoolRepository schoolRepository,
            TeacherRepository teacherRepository, StudentRepository studentRepository,
            AssessmentRepository assessmentRepository, ExamRepository examRepository) {
        this.examRepository = examRepository;
        this.studentRepository = studentRepository;
        this.assessmentRepository = assessmentRepository;
        this.repository = repository;
        this.schoolRepository = schoolRepository;
        this.teacherRepository = teacherRepository;
    }

    @Transactional(readOnly = true)
    public List<SchoolClassResponse> findAll(UUID schoolId) {
        List<SchoolClass> classes = schoolId == null ? repository.findAll() : repository.findBySchoolId(schoolId);
        return classes.stream().map(SchoolClassResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public SchoolClassResponse findById(UUID id) {
        return SchoolClassResponse.from(get(id));
    }

    public SchoolClassResponse create(SchoolClassRequest request) {
        String name = request.name().trim();
        if (repository.existsBySchoolIdAndNameIgnoreCaseAndAcademicYear(request.schoolId(), name,
                request.academicYear())) {
            throw conflict();
        }
        SchoolClass schoolClass = new SchoolClass();
        apply(schoolClass, request, name);
        return SchoolClassResponse.from(repository.save(schoolClass));
    }

    public SchoolClassResponse update(UUID id, SchoolClassRequest request) {
        SchoolClass schoolClass = get(id);
        String name = request.name().trim();
        if (repository.existsBySchoolIdAndNameIgnoreCaseAndAcademicYearAndIdNot(request.schoolId(), name,
                request.academicYear(), id)) {
            throw conflict();
        }
        apply(schoolClass, request, name);
        return SchoolClassResponse.from(schoolClass);
    }

    public void delete(UUID id) {
        SchoolClass schoolClass = get(id);
        if (teacherRepository.existsBySchoolClassId(id) || studentRepository.existsBySchoolClassId(id)
                || assessmentRepository.existsBySchoolClassId(id) || examRepository.existsBySchoolClassId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Class has linked records");
        }
        repository.delete(schoolClass);
    }

    private SchoolClass get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Class not found"));
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Class already registered for this school and year");
    }

    private void apply(SchoolClass schoolClass, SchoolClassRequest request, String name) {
        School school = schoolRepository.findById(request.schoolId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "School not found"));
        schoolClass.setName(name);
        schoolClass.setAcademicYear(request.academicYear());
        schoolClass.setSchool(school);
    }
}
