package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import com.cognit.edu.domain.dto.LicensePricingDtos.UpdateLicensePricing;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class LicensePricingServiceTest {

    @Test
    void storesPricesAsCentsAndReturnsTheUpdatedConfiguration() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LicensePricingService service = new LicensePricingService(jdbc);
        UUID actorId = UUID.randomUUID();
        LicensePricing expected = new LicensePricing(
                new BigDecimal("50.00"), new BigDecimal("500.00"), Instant.parse("2026-01-01T12:00:00Z"));
        when(jdbc.update(anyString(), eq(5000L), eq(50000L), eq(actorId))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), any(RowMapper.class))).thenReturn(expected);

        LicensePricing actual = service.update(
                new UpdateLicensePricing(new BigDecimal("50.00"), new BigDecimal("500.00")), actorId);

        assertEquals(expected, actual);
        verify(jdbc).update(anyString(), eq(5000L), eq(50000L), eq(actorId));
    }
}
