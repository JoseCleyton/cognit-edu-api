package com.cognit.edu.master;

import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterLicenseRepository extends JpaRepository<MasterLicense, UUID> {

    @EntityGraph(attributePaths = {"network", "tenant"})
    Slice<MasterLicense> findAllByOrderByCreatedAtDescIdAsc(Pageable pageable);
}
