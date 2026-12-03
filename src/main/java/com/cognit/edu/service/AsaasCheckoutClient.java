package com.cognit.edu.service;

import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.CheckoutResult;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod;
import com.cognit.edu.master.LicenseType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class AsaasCheckoutClient {

    private final RestClient restClient;
    private final String apiKey;
    private final String checkoutBaseUrl;

    public AsaasCheckoutClient(
            @Value("${asaas.api-url:https://api-sandbox.asaas.com/v3}") String apiUrl,
            @Value("${asaas.api-key:}") String apiKey,
            @Value("${asaas.checkout-base-url:https://sandbox.asaas.com/checkoutSession/show?id=}") String checkoutBaseUrl) {
        this.restClient = RestClient.builder().baseUrl(apiUrl).build();
        this.apiKey = apiKey;
        this.checkoutBaseUrl = checkoutBaseUrl;
    }

    public record CustomerAddress(String street, String number, String complement, String neighborhood,
                                  String postalCode) {
    }

    public CheckoutResult createCheckout(
            UUID requestId, LicenseType licenseType, BillingPeriod billingPeriod,
            String applicantName, String email, String phone, String taxId, CustomerAddress address,
            PaymentMethod paymentMethod, long priceCents, String appPublicUrl) {
        if (apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Asaas is not configured");
        }
        String chargeType = paymentMethod == PaymentMethod.PIX ? "DETACHED" : "RECURRENT";
        Map<String, Object> checkout = new java.util.HashMap<>();
        checkout.put("billingTypes", List.of(paymentMethod.name()));
        checkout.put("chargeTypes", List.of(chargeType));
        checkout.put("minutesToExpire", 60);
        checkout.put("externalReference", requestId.toString());
        checkout.put("customerData", customerData(applicantName, email, taxId, phone, address));
        checkout.put("items", List.of(Map.of(
                "name", licenseName(licenseType),
                "description", licenseName(licenseType) + " CognitEdu - " + billingPeriod.name(),
                "quantity", 1,
                "value", BigDecimal.valueOf(priceCents, 2))));
        checkout.put("callback", Map.of(
                "successUrl", appPublicUrl + "/cadastro?pagamento=confirmacao&solicitacao=" + requestId,
                "cancelUrl", appPublicUrl + "/cadastro?pagamento=cancelado&solicitacao=" + requestId,
                "expiredUrl", appPublicUrl + "/cadastro?pagamento=expirado&solicitacao=" + requestId));
        if (chargeType.equals("RECURRENT")) {
            checkout.put("subscription", Map.of(
                    "cycle", billingPeriod == BillingPeriod.MONTHLY ? "MONTHLY" : "YEARLY",
                    "nextDueDate", LocalDate.now().plusDays(1).atStartOfDay()
                            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))));
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> response = restClient.post()
                    .uri("/checkouts")
                    .header("access_token", apiKey)
                    .body(checkout)
                    .retrieve()
                    .body(Map.class);
            if (response == null || !(response.get("id") instanceof String checkoutId) || checkoutId.isBlank()) {
                throw new IllegalStateException("Asaas returned an invalid checkout response");
            }
            return new CheckoutResult(checkoutId, checkoutBaseUrl + checkoutId, null, null, null);
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "Asaas could not create the checkout", exception);
        }
    }

    public PixAutomaticResult createPixAutomatic(
            UUID requestId, BillingPeriod billingPeriod, String applicantName, String email,
            String phone, String taxId, CustomerAddress address, long priceCents) {
        if (apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Asaas is not configured");
        }
        try {
            Map<String, Object> customerData = customerData(applicantName, email, taxId, phone, address);
            customerData.put("externalReference", requestId.toString());
            Map<String, Object> customer = post("/customers", customerData);
            Object customerValue = customer.get("id");
            if (!(customerValue instanceof String customerId) || customerId.isBlank()) {
                throw new IllegalStateException("Asaas returned an invalid customer response");
            }
            BigDecimal amount = BigDecimal.valueOf(priceCents, 2);
            Map<String, Object> authorization = new java.util.HashMap<>();
            authorization.put("customerId", customerId);
            authorization.put("contractId", requestId.toString().replace("-", ""));
            authorization.put("description", "CognitEdu - assinatura");
            authorization.put("frequency", billingPeriod == BillingPeriod.MONTHLY ? "MONTHLY" : "ANNUALLY");
            authorization.put("startDate", LocalDate.now().plusDays(1).toString());
            authorization.put("value", amount);
            authorization.put("paymentCreationMode", "SUBSCRIPTION");
            authorization.put("retryPolicy", "ALLOW_THREE_IN_SEVEN_DAYS");
            authorization.put("immediateQrCode", Map.of(
                    "expirationSeconds", 3600,
                    "originalValue", amount,
                    "description", "Primeiro pagamento CognitEdu"));
            Map<String, Object> response = post("/pix/automatic/authorizations", authorization);
            Object authorizationValue = response.get("id");
            Object payloadValue = response.get("payload");
            Object imageValue = response.get("encodedImage");
            if (!(authorizationValue instanceof String authorizationId) || authorizationId.isBlank()
                    || !(payloadValue instanceof String payload) || payload.isBlank()
                    || !(imageValue instanceof String image) || image.isBlank()) {
                throw new IllegalStateException("Asaas returned an invalid Pix Automatic authorization");
            }
            String subscriptionId = response.get("subscriptionId") instanceof String value ? value : null;
            return new PixAutomaticResult(
                    customerId, authorizationId, subscriptionId, image, payload, Instant.now().plus(1, ChronoUnit.HOURS));
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "Asaas could not create the Pix Automatic authorization", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> customerData(
            String name, String email, String taxId, String phone, CustomerAddress address) {
        String digitsPhone = phone.replaceAll("\\D", "");
        if (phone.trim().startsWith("+55")) {
            digitsPhone = digitsPhone.substring(2);
        }
        Map<String, Object> data = new java.util.HashMap<>();
        data.put("name", name);
        data.put("email", email);
        data.put("cpfCnpj", taxId);
        data.put("phone", digitsPhone);
        data.put("mobilePhone", digitsPhone);
        data.put("address", address.street());
        data.put("addressNumber", address.number());
        if (address.complement() != null) {
            data.put("complement", address.complement());
        }
        data.put("province", address.neighborhood());
        data.put("postalCode", address.postalCode().replaceAll("\\D", ""));
        return data;
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        Map<?, ?> response = restClient.post()
                .uri(path)
                .header("access_token", apiKey)
                .body(body)
                .retrieve()
                .body(Map.class);
        if (response == null) {
            throw new IllegalStateException("Asaas returned an empty response");
        }
        return (Map<String, Object>) response;
    }

    public record PixAutomaticResult(
            String customerId, String authorizationId, String subscriptionId,
            String qrCodeImage, String qrCodePayload, Instant expiresAt) {
    }

    private String licenseName(LicenseType type) {
        return switch (type) {
            case NETWORK -> "Licença de Rede";
            case SCHOOL -> "Licença de Escola";
            case INDIVIDUAL -> "Licença Individual";
        };
    }
}
