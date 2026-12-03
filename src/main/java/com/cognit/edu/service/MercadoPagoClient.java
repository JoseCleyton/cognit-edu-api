package com.cognit.edu.service;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class MercadoPagoClient {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoClient.class);

    private final RestClient restClient;
    private final String accessToken;

    public MercadoPagoClient(
            @Value("${mercado-pago.api-url:https://api.mercadopago.com}") String apiUrl,
            @Value("${mercado-pago.access-token:}") String accessToken) {
        this.restClient = RestClient.builder().baseUrl(apiUrl).build();
        this.accessToken = accessToken;
    }

    public PixPayment createPixPayment(
            UUID requestId, UUID idempotencyKey, String email, long priceCents) {
        requireAccessToken();
        Map<String, Object> body = Map.of(
                "transaction_amount", BigDecimal.valueOf(priceCents, 2),
                "description", "Licença CognitEdu",
                "payment_method_id", "pix",
                "external_reference", requestId.toString(),
                "payer", Map.of("email", email));
        try {
            Map<?, ?> response = restClient.post()
                    .uri("/v1/payments")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .header("X-Idempotency-Key", idempotencyKey.toString())
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            if (response == null || !(response.get("id") instanceof Number id)
                    || !(response.get("point_of_interaction") instanceof Map<?, ?> interaction)
                    || !(interaction.get("transaction_data") instanceof Map<?, ?> data)
                    || !(data.get("qr_code") instanceof String payload) || payload.isBlank()
                    || !(data.get("qr_code_base64") instanceof String image) || image.isBlank()
                    || !(response.get("date_of_expiration") instanceof String expiresAt)) {
                throw new IllegalStateException("Mercado Pago returned an invalid Pix payment");
            }
            return new PixPayment(id.toString(), image, payload, OffsetDateTime.parse(expiresAt).toInstant());
        } catch (RestClientResponseException exception) {
            log.warn("Mercado Pago Pix checkout returned HTTP {}", exception.getStatusCode().value());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not create the Pix payment",
                    exception);
        }
    }

    public Subscription createSubscription(
            UUID requestId, String email, BillingPeriod period, long priceCents, String backUrl) {
        requireAccessToken();
        Map<String, Object> body = Map.of(
                "reason", "Licença CognitEdu",
                "external_reference", requestId.toString(),
                "payer_email", email,
                "auto_recurring", Map.of(
                        "frequency", period == BillingPeriod.MONTHLY ? 1 : 12,
                        "frequency_type", "months",
                        "transaction_amount", BigDecimal.valueOf(priceCents, 2),
                        "currency_id", "BRL"),
                "back_url", backUrl,
                "status", "pending");
        try {
            Map<?, ?> response = restClient.post()
                    .uri("/preapproval")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            if (response == null || !(response.get("id") instanceof String id) || id.isBlank()
                    || !(response.get("init_point") instanceof String url) || url.isBlank()) {
                throw new IllegalStateException("Mercado Pago returned an invalid subscription");
            }
            return new Subscription(id, url);
        } catch (RestClientResponseException exception) {
            log.warn("Mercado Pago subscription checkout returned HTTP {}", exception.getStatusCode().value());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not create the subscription",
                    exception);
        }
    }

    public Payment getPayment(String id) {
        Map<?, ?> response = get("/v1/payments/{id}", id);
        Object paymentId = response.get("id");
        if (!(paymentId instanceof Number) || !paymentId.toString().equals(id)
                || !(response.get("status") instanceof String status)
                || !(response.get("payment_method_id") instanceof String method)
                || !(response.get("currency_id") instanceof String currency)
                || response.get("transaction_amount") == null) {
            throw new IllegalStateException("Mercado Pago returned an invalid payment");
        }
        String reference = response.get("external_reference") instanceof String value ? value : null;
        if ("pix".equals(method) && (reference == null || reference.isBlank())) {
            throw new IllegalStateException("Mercado Pago returned a Pix payment without a reference");
        }
        return new Payment(id, reference, status, method, currency,
                new BigDecimal(response.get("transaction_amount").toString()));
    }

    public SubscriptionPayment getSubscriptionPayment(String id) {
        Map<?, ?> response = get("/authorized_payments/{id}", id);
        Object invoiceId = response.get("id");
        if (!(invoiceId instanceof Number) || !invoiceId.toString().equals(id)
                || !(response.get("preapproval_id") instanceof String subscriptionId)
                || !(response.get("currency_id") instanceof String currency)
                || response.get("transaction_amount") == null) {
            throw new IllegalStateException("Mercado Pago returned an invalid subscription payment");
        }
        String status = null;
        if (response.get("payment") != null) {
            if (!(response.get("payment") instanceof Map<?, ?> payment)
                    || !(payment.get("status") instanceof String paymentStatus)) {
                throw new IllegalStateException("Mercado Pago returned an invalid subscription payment status");
            }
            status = paymentStatus;
        }
        return new SubscriptionPayment(id, subscriptionId, status, currency,
                new BigDecimal(response.get("transaction_amount").toString()));
    }

    public List<String> getSubscriptionPaymentIds(String subscriptionId) {
        requireAccessToken();
        List<String> ids = new ArrayList<>();
        int offset = 0;
        int limit = 100;
        while (true) {
            Map<?, ?> response;
            int pageOffset = offset;
            try {
                response = restClient.get()
                        .uri(builder -> builder.path("/authorized_payments/search")
                                .queryParam("preapproval_id", subscriptionId)
                                .queryParam("offset", pageOffset)
                                .queryParam("limit", limit).build())
                        .headers(headers -> headers.setBearerAuth(accessToken))
                        .retrieve().body(Map.class);
            } catch (RestClientResponseException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Mercado Pago could not retrieve subscription payments", exception);
            }

            if (response == null || !(response.get("results") instanceof List<?> results)
                    || !(response.get("paging") instanceof Map<?, ?> paging)
                    || !(paging.get("total") instanceof Number total) || total.longValue() < 0) {
                throw new IllegalStateException("Mercado Pago returned invalid subscription payments");
            }
            for (Object entry : results) {
                if (!(entry instanceof Map<?, ?> invoice)
                        || !subscriptionId.equals(invoice.get("preapproval_id"))) {
                    throw new IllegalStateException("Mercado Pago returned an unrelated subscription payment");
                }
                if (invoice.get("payment") == null) {
                    continue;
                }
                if (!(invoice.get("payment") instanceof Map<?, ?> payment)
                        || !(payment.get("id") instanceof Number id)) {
                    throw new IllegalStateException("Mercado Pago returned an invalid subscription payment");
                }
                ids.add(id.toString());
            }
            offset += results.size();
            if (offset >= total.longValue()) {
                return ids;
            }
            if (results.isEmpty()) {
                throw new IllegalStateException("Mercado Pago returned incomplete subscription payments");
            }
        }
    }

    public List<String> getPaymentIdsByReference(UUID requestId) {
        requireAccessToken();
        List<String> ids = new ArrayList<>();
        int offset = 0;
        int limit = 100;
        while (true) {
            int pageOffset = offset;
            Map<?, ?> response;
            try {
                response = restClient.get()
                        .uri(builder -> builder.path("/v1/payments/search")
                                .queryParam("external_reference", requestId.toString())
                                .queryParam("offset", pageOffset).queryParam("limit", limit).build())
                        .headers(headers -> headers.setBearerAuth(accessToken))
                        .retrieve().body(Map.class);
            } catch (RestClientResponseException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Mercado Pago could not search payments", exception);
            }
            if (response == null || !(response.get("results") instanceof List<?> results)
                    || !(response.get("paging") instanceof Map<?, ?> paging)
                    || !(paging.get("total") instanceof Number total) || total.longValue() < 0) {
                throw new IllegalStateException("Mercado Pago returned invalid payments");
            }
            for (Object entry : results) {
                if (!(entry instanceof Map<?, ?> payment)
                        || !requestId.toString().equals(payment.get("external_reference"))
                        || !(payment.get("id") instanceof Number id)) {
                    throw new IllegalStateException("Mercado Pago returned an unrelated or invalid payment");
                }
                ids.add(id.toString());
            }
            offset += results.size();
            if (offset >= total.longValue()) {
                return ids;
            }
            if (results.isEmpty()) {
                throw new IllegalStateException("Mercado Pago returned incomplete payments");
            }
        }
    }

    private Map<?, ?> get(String path, String id) {
        requireAccessToken();
        if (id == null || !id.matches("[0-9]+")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Mercado Pago payment id");
        }
        try {
            Map<?, ?> response = restClient.get()
                    .uri(path, id)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(Map.class);
            if (response == null) {
                throw new IllegalStateException("Mercado Pago returned an empty response");
            }
            return response;
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not retrieve the payment",
                    exception);
        }
    }

    public void requireAccessToken() {
        if (accessToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Mercado Pago is not configured");
        }
    }

    public record PixPayment(String id, String qrCodeImage, String qrCodePayload, Instant expiresAt) {
    }

    public record Subscription(String id, String url) {
    }

    public record Payment(String id, String externalReference, String status, String method, String currency,
                          BigDecimal amount) {
    }

    public record SubscriptionPayment(
            String id, String subscriptionId, String status, String currency, BigDecimal amount) {
    }
}
