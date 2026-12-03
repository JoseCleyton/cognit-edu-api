package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.School;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SchoolRepository extends JpaRepository<School, UUID> {

    Optional<School> findByTaxId(String taxId);

    List<School> findByActiveTrue();
}
