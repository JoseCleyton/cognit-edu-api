package com.cognit.edu.domain.dto;

import com.cognit.edu.master.LicenseType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class AccessRequestDtos {

    public static final String PHONE_PATTERN =
            "^(?:\\+55[ .-]?)?\\(?[0-9]{2}\\)?[ .-]?[0-9]{4,5}[ .-]?[0-9]{4}$";

    private AccessRequestDtos() {
    }

    public record CreateAccessRequest(
            @NotNull LicenseType licenseType,
            @NotBlank @Size(max = 200) String applicantName,
            @NotBlank @Email @Size(max = 320) String email,
            @NotBlank @Pattern(regexp = PHONE_PATTERN) String phone,
            @NotBlank @Size(max = 500) String address,
            @NotBlank @Size(max = 20) String addressNumber,
            @Size(max = 120) String complement,
            @NotBlank @Size(max = 120) String neighborhood,
            @NotBlank @Pattern(regexp = "^\\d{5}-?\\d{3}$") String postalCode,
            @NotBlank @Size(max = 120) String occupation,
            @Size(max = 18) String taxId,
            @Size(max = 200) String organizationName,
            @NotNull BillingPeriod billingPeriod,
            @AssertTrue boolean contactConsent) {
    }

    public enum BillingPeriod {
        MONTHLY,
        ANNUAL
    }

    public enum AccessRequestStatus {
        REQUESTED,
        PAYMENT_PENDING,
        PAID,
        REJECTED
    }

    public enum PaymentStatus {
        NOT_STARTED,
        PENDING,
        RECEIVED,
        OVERDUE,
        FAILED,
        REFUNDED
    }

    public enum PaymentMethod {
        PIX,
        CREDIT_CARD,
        PIX_AUTOMATIC,
        CHECKOUT_PRO
    }

    public record CreateCheckout(@NotNull PaymentMethod paymentMethod, @NotNull BillingPeriod billingPeriod) {
    }

    public record CheckoutResult(
            String checkoutId, String url, String qrCodeImage, String qrCodePayload, Instant qrCodeExpiresAt) {
    }

    public record AsaasWebhook(
            String id, String event, CheckoutEvent checkout, AuthorizationEvent authorization, PaymentEvent payment) {
    }

    public record CheckoutEvent(String id, String status) {
    }

    public record AuthorizationEvent(String id, String status, String subscriptionId) {
    }

    public record PaymentEvent(String id, String subscription, String customer, String status) {
    }

    public record PublicRequestStatus(AccessRequestStatus status, PaymentStatus paymentStatus) {
    }

    public record CreatedAccessRequest(UUID id, AccessRequestStatus status, Instant createdAt, String activationToken) {
    }

    public record AccessRequestSummary(
            UUID id, LicenseType licenseType, BillingPeriod billingPeriod, String applicantName, String email,
            String phone, String address, String occupation, String taxId, String organizationName,
            AccessRequestStatus status, PaymentStatus paymentStatus, PaymentMethod paymentMethod,
            Long priceCents, String asaasCheckoutId, UUID provisionedUserId, Instant createdAt, Instant updatedAt) {
    }

    public record AccessRequestPage( java.util.List<AccessRequestSummary> items, int page, int size, boolean hasNext) {
    }
}
