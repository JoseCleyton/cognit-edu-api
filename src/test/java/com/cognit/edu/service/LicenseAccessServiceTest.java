package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class LicenseAccessServiceTest {

    @Test
    void enforcementOffPreservesExistingAccessWithoutQueryingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LicenseAccessService service = new LicenseAccessService(jdbc, false);

        assertTrue(service.hasNetworkAccess(null));
        assertTrue(service.hasTenantAccess(null));
        assertFalse(service.isEnforcementEnabled());
        verifyNoInteractions(jdbc);
    }

    @Test
    void checksNetworkLicenseForNetworkUsers() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        UUID networkId = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq(networkId))).thenReturn(false);
        LicenseAccessService service = new LicenseAccessService(jdbc, true);

        assertFalse(service.hasNetworkAccess(networkId));
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), eq(networkId));
        assertFalse(service.hasNetworkAccess(null));
    }

    @Test
    void resolvesTenantThroughItsOwningNetworkOrDirectLicense() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq("school_one"))).thenReturn(true);
        LicenseAccessService service = new LicenseAccessService(jdbc, true);

        assertTrue(service.hasTenantAccess("school_one"));
        assertFalse(service.hasTenantAccess(""));
        verify(jdbc).queryForObject(anyString(), eq(Boolean.class), eq("school_one"));
    }
}
