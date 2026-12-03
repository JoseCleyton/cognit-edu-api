package com.cognit.edu.service;

import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import com.cognit.edu.domain.dto.LicensePricingDtos.UpdateLicensePricing;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LicensePricingService {

    private static final RowMapper<LicensePricing> PRICING_MAPPER = (rs, row) -> new LicensePricing(
            BigDecimal.valueOf(rs.getLong("monthly_price_cents"), 2),
            BigDecimal.valueOf(rs.getLong("annual_price_cents"), 2),
            rs.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbc;

    public LicensePricingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public LicensePricing get() {
        return jdbc.queryForObject("""
                SELECT monthly_price_cents, annual_price_cents, updated_at
                FROM cognitedu_master.license_pricing
                WHERE id = 1""", PRICING_MAPPER);
    }

    @Transactional
    public LicensePricing update(UpdateLicensePricing request, UUID actorId) {
        int updated = jdbc.update("""
                UPDATE cognitedu_master.license_pricing
                SET monthly_price_cents = ?, annual_price_cents = ?, updated_at = now(), updated_by = ?
                WHERE id = 1""",
                toCents(request.monthlyPrice()), toCents(request.annualPrice()), actorId);
        if (updated != 1) {
            throw new IllegalStateException("License pricing configuration is missing");
        }
        return get();
    }

    private long toCents(BigDecimal price) {
        return price.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
    }
}
