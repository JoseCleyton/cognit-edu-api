package com.cognit.edu.service;

import com.cognit.edu.domain.School;
import com.cognit.edu.domain.dto.SchoolRequest;
import com.cognit.edu.domain.dto.SchoolResponse;
import com.cognit.edu.domain.repository.PrincipalRepository;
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
public class SchoolService {

    private final SchoolRepository repository;

    private final PrincipalRepository principalRepository;
    private final TeacherRepository teacherRepository;
    private final SubjectRepository subjectRepository;
    private final SchoolClassRepository classRepository;

    public SchoolService(SchoolRepository repository, PrincipalRepository principalRepository,
            TeacherRepository teacherRepository, SubjectRepository subjectRepository,
            SchoolClassRepository classRepository) {
        this.classRepository = classRepository;
        this.teacherRepository = teacherRepository;
        this.subjectRepository = subjectRepository;
        this.repository = repository;
        this.principalRepository = principalRepository;
    }

    @Transactional(readOnly = true)
    public List<SchoolResponse> findAll() {
        return repository.findAll().stream().map(SchoolResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public SchoolResponse findById(UUID id) {
        return SchoolResponse.from(get(id));
    }

    public SchoolResponse create(SchoolRequest request) {
        assertTaxIdAvailable(request.taxId(), null);
        School school = new School();
        apply(school, request);
        return SchoolResponse.from(repository.save(school));
    }

    public SchoolResponse update(UUID id, SchoolRequest request) {
        School school = get(id);
        assertTaxIdAvailable(request.taxId(), id);
        apply(school, request);
        return SchoolResponse.from(school);
    }

    public void delete(UUID id) {
        School school = get(id);
        if (principalRepository.existsBySchoolId(id) || teacherRepository.existsBySchoolId(id)
                || subjectRepository.existsBySchoolId(id) || classRepository.existsBySchoolId(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "School has linked records");
        }
        repository.delete(school);
    }

    private School get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found"));
    }

    private void assertTaxIdAvailable(String taxId, UUID currentId) {
        if (taxId == null || taxId.isBlank()) {
            return;
        }
        repository.findByTaxId(taxId)
                .filter(existing -> !existing.getId().equals(currentId))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Tax id already registered");
                });
    }

    private void apply(School school, SchoolRequest request) {
        school.setName(request.name().trim());
        school.setTaxId(request.taxId() == null || request.taxId().isBlank() ? null : request.taxId().trim());
        school.setAddress(request.address());
        if (request.active() != null) {
            school.setActive(request.active());
        }
    }
}
