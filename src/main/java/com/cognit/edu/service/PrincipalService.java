package com.cognit.edu.service;

import com.cognit.edu.domain.Principal;
import com.cognit.edu.domain.School;
import com.cognit.edu.domain.dto.PrincipalRequest;
import com.cognit.edu.domain.dto.PrincipalResponse;
import com.cognit.edu.domain.repository.PrincipalRepository;
import com.cognit.edu.domain.repository.SchoolRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class PrincipalService {

    private final PrincipalRepository repository;
    private final SchoolRepository schoolRepository;

    public PrincipalService(PrincipalRepository repository, SchoolRepository schoolRepository) {
        this.repository = repository;
        this.schoolRepository = schoolRepository;
    }

    @Transactional(readOnly = true)
    public List<PrincipalResponse> findAll() {
        return repository.findAll().stream().map(PrincipalResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public PrincipalResponse findById(UUID id) {
        return PrincipalResponse.from(get(id));
    }

    public PrincipalResponse create(PrincipalRequest request) {
        Principal principal = new Principal();
        apply(principal, request);
        return PrincipalResponse.from(repository.save(principal));
    }

    public PrincipalResponse update(UUID id, PrincipalRequest request) {
        Principal principal = get(id);
        apply(principal, request);
        return PrincipalResponse.from(principal);
    }

    public void delete(UUID id) {
        repository.delete(get(id));
    }

    private Principal get(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Principal not found"));
    }

    private void apply(Principal principal, PrincipalRequest request) {
        School school = schoolRepository.findById(request.schoolId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "School not found"));
        principal.setName(request.name().trim());
        principal.setAddress(request.address());
        principal.setBirthDate(request.birthDate());
        principal.setSchool(school);
    }
}
