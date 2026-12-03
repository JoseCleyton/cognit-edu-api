package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cognit.edu.master.LicenseStatus;
import com.cognit.edu.master.LicenseType;
import com.cognit.edu.master.MasterLicense;
import com.cognit.edu.master.MasterLicenseRepository;
import com.cognit.edu.master.MasterNetwork;
import com.cognit.edu.master.MasterTenant;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class LicenseServiceTest {

    private final MasterLicenseRepository repository = mock(MasterLicenseRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final LicenseService service = new LicenseService(repository, jdbc);

    @Test
    void listsProvisionalAndTenantLicensesWithTheirScopes() {
        UUID networkId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        MasterNetwork network = mock(MasterNetwork.class);
        when(network.getId()).thenReturn(networkId);
        when(network.getName()).thenReturn("Rede");
        MasterTenant tenant = mock(MasterTenant.class);
        when(tenant.getId()).thenReturn(tenantId);
        when(tenant.getName()).thenReturn("Escola");
        MasterLicense provisional = mock(MasterLicense.class);
        when(provisional.getStatus()).thenReturn(LicenseStatus.PROVISIONAL);
        when(provisional.getNetwork()).thenReturn(network);
        when(provisional.getCreatedAt()).thenReturn(createdAt);
        MasterLicense school = mock(MasterLicense.class);
        when(school.getType()).thenReturn(LicenseType.SCHOOL);
        when(school.getStatus()).thenReturn(LicenseStatus.ACTIVE);
        when(school.getTenant()).thenReturn(tenant);
        when(school.getCreatedAt()).thenReturn(createdAt);
        PageRequest request = PageRequest.of(0, 2);
        when(repository.findAllByOrderByCreatedAtDescIdAsc(request))
                .thenReturn(new SliceImpl<>(List.of(provisional, school), request, true));

        LicenseService.LicensePage result = service.list(0, 2);

        assertEquals(2, result.items().size());
        assertTrue(result.hasNext());
        assertEquals(0, result.page());
        assertEquals(2, result.size());
        assertNull(result.items().get(0).type());
        assertEquals(networkId, result.items().get(0).networkId());
        assertEquals("Rede", result.items().get(0).networkName());
        assertNull(result.items().get(0).tenantId());
        assertEquals(LicenseType.SCHOOL, result.items().get(1).type());
        assertEquals(tenantId, result.items().get(1).tenantId());
        assertEquals("Escola", result.items().get(1).tenantName());
        assertNull(result.items().get(1).networkId());
        assertEquals(createdAt, result.items().get(1).createdAt());
        verify(repository).findAllByOrderByCreatedAtDescIdAsc(request);
    }

    @Test
    void rejectsInvalidPaginationWithoutQueryingDatabase() {
        for (int[] values : List.of(new int[] {-1, 25}, new int[] {0, 0}, new int[] {0, 101},
                new int[] {Integer.MAX_VALUE, 2})) {
            ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                    () -> service.list(values[0], values[1]));
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        }
        verifyNoInteractions(repository);
    }

    @Test
    void returnsEmptyLastPage() {
        PageRequest request = PageRequest.of(1, 25);
        when(repository.findAllByOrderByCreatedAtDescIdAsc(request))
                .thenReturn(new SliceImpl<>(List.of(), request, false));
        LicenseService.LicensePage result = service.list(1, 25);
        assertTrue(result.items().isEmpty());
        assertFalse(result.hasNext());
    }

    @Test
    void activatesMatchingNetworkWithExpiryAndAudit() {
        UUID id = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID networkId = UUID.randomUUID();
        LocalDate expiresOn = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")).plusDays(30);
        MasterNetwork network = mock(MasterNetwork.class);
        when(network.getId()).thenReturn(networkId);
        when(network.getName()).thenReturn("Rede");
        MasterLicense license = mock(MasterLicense.class);
        when(license.getId()).thenReturn(id);
        when(license.getNetwork()).thenReturn(network);
        when(license.getStatus()).thenReturn(LicenseStatus.PROVISIONAL);
        when(license.getCreatedAt()).thenReturn(Instant.now());
        when(repository.findById(id)).thenReturn(Optional.of(license));
        when(repository.save(license)).thenReturn(license);

        service.update(id,
                new LicenseService.UpdateLicenseRequest(LicenseType.NETWORK, LicenseStatus.ACTIVE, expiresOn,
                        "Pagamento confirmado"),
                actorId);

        verify(license).setType(LicenseType.NETWORK);
        verify(license).setStatus(LicenseStatus.ACTIVE);
        verify(license).setExpiresOn(expiresOn);
        verify(license).setManuallyGranted(true);
        verify(license).setUpdatedBy(actorId);
        verify(repository).save(license);
        verify(jdbc).update(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    @Test
    void rejectsActivationForMismatchedScopeOrExpiredDate() {
        UUID id = UUID.randomUUID();
        MasterLicense license = mock(MasterLicense.class);
        when(license.getNetwork()).thenReturn(mock(MasterNetwork.class));
        when(repository.findById(id)).thenReturn(Optional.of(license));

        ResponseStatusException mismatch = assertThrows(ResponseStatusException.class, () -> service.update(id,
                new LicenseService.UpdateLicenseRequest(LicenseType.SCHOOL, LicenseStatus.ACTIVE,
                        LocalDate.now().plusDays(1), "Motivo"), UUID.randomUUID()));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, mismatch.getStatusCode());

        ResponseStatusException expired = assertThrows(ResponseStatusException.class, () -> service.update(id,
                new LicenseService.UpdateLicenseRequest(LicenseType.NETWORK, LicenseStatus.ACTIVE,
                        LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo")).minusDays(1), "Motivo"),
                UUID.randomUUID()));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, expired.getStatusCode());
        verifyNoInteractions(jdbc);
    }

}
