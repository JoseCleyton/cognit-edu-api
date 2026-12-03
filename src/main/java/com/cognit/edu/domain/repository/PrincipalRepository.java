package com.cognit.edu.domain.repository;

import com.cognit.edu.domain.Principal;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrincipalRepository extends JpaRepository<Principal, UUID> {

    boolean existsBySchoolId(UUID schoolId);
}
