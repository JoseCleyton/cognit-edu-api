package com.cognit.edu.service;

import com.cognit.edu.domain.School;
import com.cognit.edu.domain.SchoolClass;
import com.cognit.edu.domain.Subject;
import com.cognit.edu.domain.Teacher;
import com.cognit.edu.domain.dto.TeacherRequest;
import com.cognit.edu.domain.dto.TeacherResponse;
import com.cognit.edu.domain.repository.ExamRepository;
import com.cognit.edu.domain.repository.SchoolClassRepository;
import com.cognit.edu.domain.repository.SchoolRepository;
import com.cognit.edu.domain.repository.SubjectRepository;
import com.cognit.edu.domain.repository.TeacherRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class TeacherService {

    private final TeacherRepository repository;
    private final SchoolRepository schoolRepository;
    private final SchoolClassRepository classRepository;
    private final SubjectRepository subjectRepository;
    private final ExamRepository examRepository;

    public TeacherService(TeacherRepository repository, SchoolRepository schoolRepository,
            SchoolClassRepository classRepository, SubjectRepository subjectRepository,
            ExamRepository examRepository) {
        this.examRepository = examRepository;
        this.repository = repository;
        this.schoolRepository = schoolRepository;
        this.classRepository = classRepository;
        this.subjectRepository = subjectRepository;
    }

    @Transactional(readOnly = true)
    public List<TeacherResponse> findAll() {
        return repository.findAll().stream().map(TeacherResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public TeacherResponse findById(UUID id) {
        return TeacherResponse.from(get(id));
    }

    public TeacherResponse create(TeacherRequest request) {
        assertSubjectFreeInClass(request, null);
        Teacher teacher = new Teacher();
        apply(teacher, request);
        return TeacherResponse.from(repository.save(teacher));
    }

    public TeacherResponse update(UUID id, TeacherRequest request) {
        Teacher teacher = get(id);
        assertSubjectFreeInClass(request, id);
        apply(teacher, request);
        return TeacherResponse.from(teacher);
    }

    // A class can have only one teacher per subject.
    private void assertSubjectFreeInClass(TeacherRequest request, UUID currentId) {
        if (request.schoolClassId() == null || request.subjectId() == null) {
            return;
        }
        boolean taken = currentId == null
                ? repository.existsBySchoolClassIdAndSpecializationId(request.schoolClassId(), request.subjectId())
                : repository.existsBySchoolClassIdAndSpecializationIdAndIdNot(
                        request.schoolClassId(), request.subjectId(), currentId);
        if (taken) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This class already has a teacher for this subject");
        }
    }

    public void delete(UUID id) {
        Teacher teacher = get(id);
        if (examRepository.existsByTeacherId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Teacher has registered exams");
        }
        repository.delete(teacher);
    }

    private Teacher get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Teacher not found"));
    }

    private void apply(Teacher teacher, TeacherRequest request) {
        School school = schoolRepository.findById(request.schoolId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "School not found"));

        SchoolClass schoolClass = null;
        if (request.schoolClassId() != null) {
            schoolClass = classRepository.findById(request.schoolClassId())
                    .filter(c -> c.getSchool().getId().equals(school.getId()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Class not found in this school"));
        }

        Subject subject = null;
        if (request.subjectId() != null) {
            subject = subjectRepository.findById(request.subjectId())
                    .filter(s -> s.getSchool().getId().equals(school.getId()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Subject not found in this school"));
        }

        teacher.setName(request.name().trim());
        teacher.setAddress(request.address());
        teacher.setPhone(request.phone());
        teacher.setEmail(request.email() == null || request.email().isBlank() ? null : request.email().trim());
        teacher.setSchool(school);
        teacher.setSchoolClass(schoolClass);
        teacher.setSpecialization(subject);
    }
}
