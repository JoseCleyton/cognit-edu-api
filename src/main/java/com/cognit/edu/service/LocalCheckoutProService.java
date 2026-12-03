package com.cognit.edu.service;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.config.CheckoutReturnUrl;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferencePayerRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.preference.Preference;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile({"local", "cloudrun"})
public class LocalCheckoutProService {
    private static final Logger log = LoggerFactory.getLogger(LocalCheckoutProService.class);

    private final JdbcTemplate jdbc;
    private final LicensePricingService pricing;
    private final MercadoPagoClient mercadoPago;
    private final TransactionTemplate transactions;
    private final PreferenceClient preferences;
    private final String accessToken;
    private final CheckoutReturnUrl returnUrl;

    @Autowired
    public LocalCheckoutProService(JdbcTemplate jdbc, LicensePricingService pricing, MercadoPagoClient mercadoPago,
            PlatformTransactionManager manager, @Value("${mercado-pago.access-token:}") String accessToken,
            @Value("${mercado-pago.return-base-url:${MERCADO_PAGO_RETURN_BASE_URL:http://localhost:4200}}")
            String returnBaseUrl) {
        this(jdbc, pricing, mercadoPago, manager, accessToken, returnBaseUrl, new PreferenceClient());
    }

    LocalCheckoutProService(JdbcTemplate jdbc, LicensePricingService pricing, MercadoPagoClient mercadoPago,
            PlatformTransactionManager manager, String accessToken, String returnBaseUrl, PreferenceClient preferences) {
        this.jdbc = jdbc;
        this.pricing = pricing;
        this.mercadoPago = mercadoPago;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.accessToken = accessToken;
        this.returnUrl = CheckoutReturnUrl.from(returnBaseUrl);
        this.preferences = preferences;
    }

    public PreferenceResult create(UUID requestId, BillingPeriod period) {
        mercadoPago.requireAccessToken();
        Reservation reservation = transactions.execute(status -> reserve(requestId, period));
        if (reservation == null) {
            throw new IllegalStateException("Could not reserve checkout preference");
        }
        if (reservation.existing() != null) {
            return reservation.existing();
        }
        var item = PreferenceItemRequest.builder().title("Licença CognitEdu")
                .quantity(1).currencyId("BRL").unitPrice(BigDecimal.valueOf(reservation.priceCents(), 2)).build();
        var backUrls = PreferenceBackUrlsRequest.builder()
                .success(returnUrl.callback()).pending(returnUrl.callback()).failure(returnUrl.callback()).build();
        var builder = PreferenceRequest.builder().items(List.of(item)).backUrls(backUrls)
                .externalReference(requestId.toString())
                .payer(PreferencePayerRequest.builder().email(reservation.email()).build());
        if (returnUrl.secure()) {
            builder.autoReturn("approved");
        }
        var request = builder.build();
        Preference preference;
        try {
            var options = MPRequestOptions.builder().accessToken(accessToken)
                    .customHeaders(Map.of("X-Idempotency-Key", reservation.attemptId().toString())).build();
            preference = preferences.create(request, options);
        } catch (MPApiException exception) {
            log.warn("Mercado Pago preference creation returned HTTP {}: {}",
                    exception.getStatusCode(), exception.getApiResponse().getContent());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not create preference",
                    exception);
        } catch (MPException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not create preference",
                    exception);
        }
        if (preference == null || blank(preference.getId()) || blank(preference.getInitPoint())
                || blank(preference.getSandboxInitPoint())) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago returned an invalid preference");
        }
        var result = new PreferenceResult(preference.getInitPoint(), preference.getSandboxInitPoint());
        Integer updated = transactions.execute(status -> jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET mercado_pago_preference_id = ?, mercado_pago_preference_url = ?, mercado_pago_sandbox_url = ?,
                    updated_at = now()
                WHERE id = ? AND mercado_pago_attempt_id = ? AND mercado_pago_preference_id IS NULL""",
                preference.getId(), result.initPoint(), result.sandboxInitPoint(), requestId, reservation.attemptId()));
        if (updated == null || updated != 1) {
            throw new IllegalStateException("Could not store checkout preference");
        }
        log.info("Mercado Pago preference id={}, initPoint={}, sandboxInitPoint={}",
                preference.getId(), result.initPoint(), result.sandboxInitPoint());
        return result;
    }

    private Reservation reserve(UUID requestId, BillingPeriod period) {
        var details = jdbc.query("""
                SELECT email, status, payment_method, billing_period, mercado_pago_attempt_id,
                       mercado_pago_preference_id, mercado_pago_preference_url, mercado_pago_sandbox_url
                FROM cognitedu_master.access_request WHERE id = ? FOR UPDATE""",
                (rs, row) -> new Details(rs.getString("email"), rs.getString("status"),
                        rs.getString("payment_method"), rs.getString("billing_period"),
                        rs.getObject("mercado_pago_attempt_id", UUID.class), rs.getString("mercado_pago_preference_id"),
                        rs.getString("mercado_pago_preference_url"), rs.getString("mercado_pago_sandbox_url")),
                requestId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Access request not found"));
        if ("PAID".equals(details.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This access request has already been paid");
        }
        if (details.attemptId() != null) {
            if (!"CHECKOUT_PRO".equals(details.method()) || !period.name().equals(details.period())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A checkout already exists for this request");
            }
            if (blank(details.preferenceId()) || blank(details.initPoint()) || blank(details.sandboxInitPoint())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout creation requires reconciliation");
            }
            return new Reservation(details.email(), details.attemptId(), 0,
                    new PreferenceResult(details.initPoint(), details.sandboxInitPoint()));
        }
        if (details.method() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A previous checkout exists for this request");
        }
        var current = pricing.get();
        long amount = (period == BillingPeriod.MONTHLY ? current.monthlyPrice() : current.annualPrice())
                .movePointRight(2).longValueExact();
        UUID attempt = UUID.randomUUID();
        jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET mercado_pago_attempt_id = ?, payment_method = 'CHECKOUT_PRO', billing_period = ?, price_cents = ?,
                    status = 'PAYMENT_PENDING', payment_status = 'PENDING', updated_at = now()
                WHERE id = ?""", attempt, period.name(), amount, requestId);
        return new Reservation(details.email(), attempt, amount, null);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    public record PreferenceResult(String initPoint, String sandboxInitPoint) {}
    private record Reservation(String email, UUID attemptId, long priceCents, PreferenceResult existing) {}
    private record Details(String email, String status, String method, String period, UUID attemptId,
                           String preferenceId, String initPoint, String sandboxInitPoint) {}
}
