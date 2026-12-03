package com.cognit.edu.service;

import com.cognit.edu.master.NetworkDashboardSnapshot;
import com.cognit.edu.master.NetworkDashboardSnapshotRepository;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NetworkDashboardService {

    private final NetworkDashboardSnapshotRepository repository;

    public NetworkDashboardService(NetworkDashboardSnapshotRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getSnapshot(UUID networkId) {
        NetworkDashboardSnapshot snapshot = repository.findById(networkId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Network dashboard is not available"));
        return new DashboardResponse(snapshot.getNetworkId(), snapshot.getGeneratedAt(), snapshot.getMetrics());
    }

    public record DashboardResponse(UUID networkId, java.time.Instant generatedAt, Map<String, Object> metrics) {
    }
}
