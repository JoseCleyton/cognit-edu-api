package com.cognit.edu.master;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MasterUserRepository extends JpaRepository<MasterUser, UUID> {

    @EntityGraph(attributePaths = {"network", "tenant", "tenant.network"})
    Optional<MasterUser> findByEmail(String normalizedEmail);
}
