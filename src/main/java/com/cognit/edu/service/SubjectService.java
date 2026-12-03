package com.cognit.edu.service;

import com.cognit.edu.domain.School;
import com.cognit.edu.domain.Subject;
import com.cognit.edu.domain.dto.SubjectRequest;
import com.cognit.edu.domain.dto.SubjectResponse;
import com.cognit.edu.domain.repository.ExamRepository;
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
public class SubjectService {

    private final SubjectRepository repository;
    private final SchoolRepository schoolRepository;
    private final TeacherRepository teacherRepository;
    private final ExamRepository examRepository;

    public SubjectService(SubjectRepository repository, SchoolRepository schoolRepository,
            TeacherRepository teacherRepository, ExamRepository examRepository) {
        this.examRepository = examRepository;
        this.repository = repository;
        this.schoolRepository = schoolRepository;
        this.teacherRepository = teacherRepository;
    }

    @Transactional(readOnly = true)
    public List<SubjectResponse> findAll(UUID schoolId) {
        List<Subject> subjects = schoolId == null ? repository.findAll() : repository.findBySchoolId(schoolId);
        return subjects.stream().map(SubjectResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public SubjectResponse findById(UUID id) {
        return SubjectResponse.from(get(id));
    }

    public SubjectResponse create(SubjectRequest request) {
        String name = request.name().trim();
        if (repository.existsBySchoolIdAndNameIgnoreCase(request.schoolId(), name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Subject already registered for this school");
        }
        Subject subject = new Subject();
        apply(subject, request, name);
        return SubjectResponse.from(repository.save(subject));
    }

    public SubjectResponse update(UUID id, SubjectRequest request) {
        Subject subject = get(id);
        String name = request.name().trim();
        if (repository.existsBySchoolIdAndNameIgnoreCaseAndIdNot(request.schoolId(), name, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Subject already registered for this school");
        }
        apply(subject, request, name);
        return SubjectResponse.from(subject);
    }

    public void delete(UUID id) {
        Subject subject = get(id);
        if (teacherRepository.existsBySpecializationId(id) || examRepository.existsBySubjectId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Subject has linked teachers or exams");
        }
        repository.delete(subject);
    }

    private Subject get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Subject not found"));
    }

    private void apply(Subject subject, SubjectRequest request, String name) {
        School school = schoolRepository.findById(request.schoolId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "School not found"));
        subject.setName(name);
        subject.setSchool(school);
    }
}
