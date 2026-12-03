
package com.cognit.edu.service;

import com.cognit.edu.master.LicenseStatus;
import com.cognit.edu.master.LicenseType;
import com.cognit.edu.master.MasterLicense;
import com.cognit.edu.master.MasterLicenseRepository;
import com.cognit.edu.master.MasterNetwork;
import com.cognit.edu.master.MasterTenant;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LicenseService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
    private final MasterLicenseRepository repository;
    private final JdbcTemplate jdbc;

    public LicenseService(MasterLicenseRepository repository, JdbcTemplate jdbc) {
        this.repository = repository;
        this.jdbc = jdbc;
    }

    public record LicenseSummary(
            UUID id, LicenseType type, LicenseStatus status, UUID networkId, String networkName,
            UUID tenantId, String tenantName, Instant createdAt, LocalDate expiresOn, boolean manuallyGranted) {
    }

    public record LicensePage(List<LicenseSummary> items, int page, int size, boolean hasNext) {
    }

    public record UpdateLicenseRequest(LicenseType type, LicenseStatus status, LocalDate expiresOn, String reason) {
    }

    @Transactional(readOnly = true)
    public LicensePage list(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid license pagination");
        }
        Slice<MasterLicense> licenses = repository.findAllByOrderByCreatedAtDescIdAsc(PageRequest.of(page, size));
        return new LicensePage(licenses.getContent().stream().map(LicenseService::summary).toList(),
                page, size, licenses.hasNext());
    }

    @Transactional
    public LicenseSummary update(UUID licenseId, UpdateLicenseRequest request, UUID actorId) {
        if (request == null || request.type() == null || request.status() == null
                || request.reason() == null || request.reason().isBlank() || request.reason().trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "License type, status and reason are required");
        }
        if (request.status() != LicenseStatus.ACTIVE
                && request.status() != LicenseStatus.SUSPENDED
                && request.status() != LicenseStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported license status change");
        }
        MasterLicense license = repository.findById(licenseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "License not found"));
        if ((license.getNetwork() != null && request.type() != LicenseType.NETWORK)
                || (license.getTenant() != null && request.type() == LicenseType.NETWORK)
                || (license.getTenant() != null && license.getTenant().getNetwork() != null)
                || (license.getNetwork() == null && license.getTenant() == null)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "License type does not match its scope");
        }
        if (request.status() == LicenseStatus.ACTIVE) {
            if (request.expiresOn() == null || request.expiresOn().isBefore(LocalDate.now(BUSINESS_ZONE))) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Active licenses must expire today or later (America/Sao_Paulo)");
            }
        }

        LicenseType previousType = license.getType();
        LicenseStatus previousStatus = license.getStatus();
        LocalDate previousExpiresOn = license.getExpiresOn();
        license.setType(request.type());
        license.setStatus(request.status());
        license.setExpiresOn(request.expiresOn());
        license.setManuallyGranted(true);
        license.setUpdatedAt(Instant.now());
        license.setUpdatedBy(actorId);
        repository.save(license);

        jdbc.update("""
                INSERT INTO cognitedu_master.license_audit
                  (id, license_id, actor_user_id, action, previous_type, new_type, previous_status, new_status,
                   previous_expires_on, new_expires_on, reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), license.getId(), actorId, action(previousStatus, request.status()),
                previousType == null ? null : previousType.name(), request.type().name(),
                previousStatus.name(), request.status().name(), previousExpiresOn, request.expiresOn(),
                request.reason().trim(), Instant.now());
        return summary(license);
    }

    private static LicenseSummary summary(MasterLicense license) {
        MasterNetwork network = license.getNetwork();
        MasterTenant tenant = license.getTenant();
        return new LicenseSummary(license.getId(), license.getType(), license.getStatus(),
                network == null ? null : network.getId(), network == null ? null : network.getName(),
                tenant == null ? null : tenant.getId(), tenant == null ? null : tenant.getName(),
                license.getCreatedAt(), license.getExpiresOn(), license.isManuallyGranted());
    }

    private static String action(LicenseStatus previous, LicenseStatus next) {
        if (next == LicenseStatus.CANCELLED) {
            return "CANCELLED";
        }
        if (next == LicenseStatus.SUSPENDED) {
            return "SUSPENDED";
        }
        if (previous == LicenseStatus.ACTIVE) {
            return "EXTENDED";
        }
        if (previous == LicenseStatus.SUSPENDED) {
            return "REACTIVATED";
        }
        return "ACTIVATED";
    }
}
