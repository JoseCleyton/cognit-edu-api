package com.cognit.edu.master;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NetworkDashboardSnapshotRepository
        extends JpaRepository<NetworkDashboardSnapshot, UUID> {
}
