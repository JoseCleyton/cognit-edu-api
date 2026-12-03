package com.cognit.edu.master;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "network_dashboard_snapshot", schema = "cognitedu_master")
public class NetworkDashboardSnapshot {

    @Id
    @Column(name = "network_id")
    private UUID networkId;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metrics", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> metrics;

    protected NetworkDashboardSnapshot() {
    }

    public NetworkDashboardSnapshot(UUID networkId, Instant generatedAt, Map<String, Object> metrics) {
        this.networkId = networkId;
        this.generatedAt = generatedAt;
        this.metrics = metrics;
    }

    public UUID getNetworkId() {
        return networkId;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }

    public Map<String, Object> getMetrics() {
        return metrics;
    }
}
