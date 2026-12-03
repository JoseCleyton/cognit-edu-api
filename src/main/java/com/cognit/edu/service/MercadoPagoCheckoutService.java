package com.cognit.edu.service;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.CheckoutResult;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateCheckout;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod;
import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MercadoPagoCheckoutService {

    private final JdbcTemplate jdbc;
    private final LicensePricingService pricing;
    private final MercadoPagoClient client;
    private final TransactionTemplate transactions;
    private final String appPublicUrl;
    private final String webhookSecret;
    private final boolean local;

    public MercadoPagoCheckoutService(
            JdbcTemplate jdbc, LicensePricingService pricing, MercadoPagoClient client,
            PlatformTransactionManager transactionManager,
            @Value("${app.public-url:http://localhost:4200}") String appPublicUrl,
            @Value("${mercado-pago.webhook-secret:}") String webhookSecret,
            Environment environment) {
        this.jdbc = jdbc;
        this.pricing = pricing;
        this.client = client;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.appPublicUrl = appPublicUrl.replaceAll("/$", "");
        this.webhookSecret = webhookSecret;
        this.local = environment.acceptsProfiles(Profiles.of("local"));
    }

    public CheckoutResult createCheckout(UUID requestId, CreateCheckout request) {
        if (request.paymentMethod() != PaymentMethod.PIX && request.paymentMethod() != PaymentMethod.CREDIT_CARD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment method");
        }
        if (!local && webhookSecret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Mercado Pago webhook is not configured");
        }
        client.requireAccessToken();
        Reservation reservation = transactions.execute(status -> reserve(requestId, request));
        if (reservation == null) {
            throw new IllegalStateException("Could not reserve checkout");
        }
        if (reservation.existing() != null) {
            return reservation.existing();
        }

        CheckoutResult result;
        if (request.paymentMethod() == PaymentMethod.PIX) {
            var pix = client.createPixPayment(requestId, reservation.attemptId(), reservation.email(),
                    reservation.priceCents());
            result = new CheckoutResult(pix.id(), null, pix.qrCodeImage(), pix.qrCodePayload(), pix.expiresAt());
        } else {
            var subscription = client.createSubscription(requestId, reservation.email(), request.billingPeriod(),
                    reservation.priceCents(), appPublicUrl + "/pagamento/retorno?solicitacao=" + requestId);
            result = new CheckoutResult(subscription.id(), subscription.url(), null, null, null);
        }
        Integer updated = transactions.execute(status -> jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET mercado_pago_checkout_id = ?, mercado_pago_checkout_url = ?,
                    mercado_pago_qr_code_image = ?, mercado_pago_qr_code_payload = ?,
                    mercado_pago_qr_code_expires_at = ?, updated_at = now()
                WHERE id = ? AND mercado_pago_attempt_id = ? AND mercado_pago_checkout_id IS NULL""",
                result.checkoutId(), result.url(), result.qrCodeImage(), result.qrCodePayload(),
                result.qrCodeExpiresAt() == null ? null : Timestamp.from(result.qrCodeExpiresAt()),
                requestId, reservation.attemptId()));
        if (updated == null || updated != 1) {
            throw new IllegalStateException("Could not store Mercado Pago checkout");
        }
        return result;
    }

    private Reservation reserve(UUID requestId, CreateCheckout request) {
        var details = jdbc.query("""
                SELECT email, status, payment_status, payment_method, billing_period,
                       mercado_pago_attempt_id, mercado_pago_checkout_id, mercado_pago_checkout_url,
                       mercado_pago_qr_code_image, mercado_pago_qr_code_payload, mercado_pago_qr_code_expires_at
                FROM cognitedu_master.access_request WHERE id = ? FOR UPDATE""",
                (rs, row) -> new Details(
                        rs.getString("email"), rs.getString("status"), rs.getString("payment_status"),
                        rs.getString("payment_method"), rs.getString("billing_period"),
                        rs.getObject("mercado_pago_attempt_id", UUID.class),
                        rs.getString("mercado_pago_checkout_id"), rs.getString("mercado_pago_checkout_url"),
                        rs.getString("mercado_pago_qr_code_image"), rs.getString("mercado_pago_qr_code_payload"),
                        rs.getTimestamp("mercado_pago_qr_code_expires_at") == null ? null
                                : rs.getTimestamp("mercado_pago_qr_code_expires_at").toInstant()),
                requestId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Access request not found"));
        if ("PAID".equals(details.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This access request has already been paid");
        }
        if (details.attemptId() != null) {
            if (!request.paymentMethod().name().equals(details.paymentMethod())
                    || !request.billingPeriod().name().equals(details.billingPeriod())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A checkout already exists for this request");
            }
            if (details.checkoutId() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout creation requires reconciliation");
            }
            if (details.expiresAt() != null && !details.expiresAt().isAfter(Instant.now())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The Pix payment has expired");
            }
            return new Reservation(details.email(), details.attemptId(), 0,
                    new CheckoutResult(details.checkoutId(), details.url(), details.image(),
                            details.payload(), details.expiresAt()));
        }
        if (details.paymentMethod() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A previous checkout exists for this request");
        }
        LicensePricing current = pricing.get();
        long amount = (request.billingPeriod() == BillingPeriod.MONTHLY
                ? current.monthlyPrice() : current.annualPrice()).movePointRight(2).longValueExact();
        UUID attempt = UUID.randomUUID();
        jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET mercado_pago_attempt_id = ?, payment_method = ?, billing_period = ?, price_cents = ?,
                    status = 'PAYMENT_PENDING', payment_status = 'PENDING', updated_at = now()
                WHERE id = ?""",
                attempt, request.paymentMethod().name(), request.billingPeriod().name(), amount, requestId);
        return new Reservation(details.email(), attempt, amount, null);
    }

    private record Reservation(String email, UUID attemptId, long priceCents, CheckoutResult existing) {
    }

    private record Details(String email, String status, String paymentStatus, String paymentMethod,
                           String billingPeriod, UUID attemptId, String checkoutId, String url,
                           String image, String payload, Instant expiresAt) {
    }
}
