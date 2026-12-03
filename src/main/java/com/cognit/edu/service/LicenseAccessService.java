package com.cognit.edu.service;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class LicenseAccessService {

    private final JdbcTemplate jdbc;
    private final boolean enforcementEnabled;

    public LicenseAccessService(
            JdbcTemplate jdbc, @Value("${app.licensing.enforcement.enabled:false}") boolean enforcementEnabled) {
        this.jdbc = jdbc;
        this.enforcementEnabled = enforcementEnabled;
    }

    public boolean isEnforcementEnabled() {
        return enforcementEnabled;
    }

    public boolean hasNetworkAccess(UUID networkId) {
        if (!enforcementEnabled || networkId == null) {
            return !enforcementEnabled;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM cognitedu_master.license
                    WHERE network_id = ?
                      AND (status = 'PROVISIONAL'
                           OR (status = 'ACTIVE' AND expires_on >= (now() AT TIME ZONE 'America/Sao_Paulo')::date))
                )""", Boolean.class, networkId));
    }

    public boolean hasTenantAccess(String tenantSchema) {
        if (!enforcementEnabled) {
            return true;
        }
        if (tenantSchema == null || tenantSchema.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT CASE
                    WHEN tenant.network_id IS NULL THEN EXISTS (
                        SELECT 1 FROM cognitedu_master.license direct_license
                        WHERE direct_license.tenant_id = tenant.id
                          AND (direct_license.status = 'PROVISIONAL'
                               OR (direct_license.status = 'ACTIVE'
                                   AND direct_license.expires_on >= (now() AT TIME ZONE 'America/Sao_Paulo')::date))
                    )
                    ELSE EXISTS (
                        SELECT 1 FROM cognitedu_master.license network_license
                        WHERE network_license.network_id = tenant.network_id
                          AND (network_license.status = 'PROVISIONAL'
                               OR (network_license.status = 'ACTIVE'
                                   AND network_license.expires_on >= (now() AT TIME ZONE 'America/Sao_Paulo')::date))
                    )
                END
                FROM cognitedu_master.tenant tenant
                WHERE tenant.schema_name = ? AND tenant.active = TRUE""", Boolean.class, tenantSchema));
    }
}
