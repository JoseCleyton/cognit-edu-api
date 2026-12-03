package com.cognit.edu.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

public final class LicensePricingDtos {

    private LicensePricingDtos() {
    }

    public record UpdateLicensePricing(
            @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal monthlyPrice,
            @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal annualPrice) {
    }

    public record LicensePricing(BigDecimal monthlyPrice, BigDecimal annualPrice, Instant updatedAt) {
    }
}
