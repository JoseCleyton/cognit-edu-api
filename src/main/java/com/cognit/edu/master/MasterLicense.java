package com.cognit.edu.master;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "license", schema = "cognitedu_master")
public class MasterLicense {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "license_type")
    private LicenseType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LicenseStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "network_id")
    private MasterNetwork network;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id")
    private MasterTenant tenant;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @Column(name = "manually_granted", nullable = false)
    private boolean manuallyGranted;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected MasterLicense() {
    }

    public UUID getId() {
        return id;
    }

    public LicenseType getType() {
        return type;
    }

    public LicenseStatus getStatus() {
        return status;
    }

    public MasterNetwork getNetwork() {
        return network;
    }

    public MasterTenant getTenant() {
        return tenant;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getExpiresOn() {
        return expiresOn;
    }

    public boolean isManuallyGranted() {
        return manuallyGranted;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public void setType(LicenseType type) {
        this.type = type;
    }

    public void setStatus(LicenseStatus status) {
        this.status = status;
    }

    public void setExpiresOn(LocalDate expiresOn) {
        this.expiresOn = expiresOn;
    }

    public void setManuallyGranted(boolean manuallyGranted) {
        this.manuallyGranted = manuallyGranted;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public void setUpdatedBy(UUID updatedBy) {
        this.updatedBy = updatedBy;
    }
}
