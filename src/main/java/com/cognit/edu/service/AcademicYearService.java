package com.cognit.edu.service;

import com.cognit.edu.domain.AcademicYear;
import com.cognit.edu.domain.School;
import com.cognit.edu.domain.dto.AcademicYearDtos.AcademicYearResponse;
import com.cognit.edu.domain.dto.AcademicYearDtos.MinAverageRequest;
import com.cognit.edu.domain.dto.AcademicYearDtos.StartRequest;
import com.cognit.edu.domain.repository.AcademicYearRepository;
import com.cognit.edu.domain.repository.SchoolRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class AcademicYearService {

    private final AcademicYearRepository repository;
    private final SchoolRepository schoolRepository;

    public AcademicYearService(AcademicYearRepository repository, SchoolRepository schoolRepository) {
        this.repository = repository;
        this.schoolRepository = schoolRepository;
    }

    @Transactional(readOnly = true)
    public List<AcademicYearResponse> list(UUID schoolId) {
        school(schoolId);
        return repository.findBySchoolIdOrderByYearDesc(schoolId).stream().map(AcademicYearResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Optional<AcademicYear> active(UUID schoolId) {
        return repository.findBySchoolIdAndActiveTrue(schoolId);
    }

    @Transactional(readOnly = true)
    public AcademicYearResponse getActive(UUID schoolId) {
        school(schoolId);
        return active(schoolId).map(AcademicYearResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No active academic year"));
    }

    /** Starting a year closes the school's previous active year. */
    public AcademicYearResponse start(UUID schoolId, StartRequest request) {
        School school = school(schoolId);
        if (!request.endDate().isAfter(request.startDate())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The end date must be after the start date");
        }
        if (request.startDate().getYear() != request.year() && request.endDate().getYear() != request.year()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The period must include the academic year");
        }
        if (repository.existsBySchoolIdAndYear(schoolId, request.year())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This academic year was already started");
        }
        active(schoolId).ifPresent(previous -> {
            previous.setActive(false);
            repository.saveAndFlush(previous);
        });
        AcademicYear year = new AcademicYear();
        year.setSchool(school);
        year.setYear(request.year());
        year.setStartDate(request.startDate());
        year.setEndDate(request.endDate());
        year.setMinAverage(request.minAverage());
        year.setActive(true);
        return AcademicYearResponse.from(repository.save(year));
    }

    public AcademicYearResponse updateMinAverage(UUID schoolId, UUID id, MinAverageRequest request) {
        AcademicYear year = owned(schoolId, id);
        year.setMinAverage(request.minAverage());
        return AcademicYearResponse.from(repository.save(year));
    }

    public AcademicYearResponse close(UUID schoolId, UUID id) {
        AcademicYear year = owned(schoolId, id);
        year.setActive(false);
        return AcademicYearResponse.from(repository.save(year));
    }

    private AcademicYear owned(UUID schoolId, UUID id) {
        AcademicYear year = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Academic year not found"));
        if (!year.getSchool().getId().equals(schoolId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Academic year not found");
        }
        return year;
    }

    private School school(UUID schoolId) {
        return schoolRepository.findById(schoolId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "School not found"));
    }
}
