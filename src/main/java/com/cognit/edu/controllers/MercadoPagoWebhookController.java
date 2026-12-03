package com.cognit.edu.controllers;

import com.cognit.edu.service.AccessRequestService;
import com.cognit.edu.service.MercadoPagoClient;
import com.cognit.edu.service.MercadoPagoWebhookVerifier;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MercadoPagoWebhookController {

    private final MercadoPagoWebhookVerifier verifier;
    private final MercadoPagoClient client;
    private final AccessRequestService service;

    public MercadoPagoWebhookController(
            MercadoPagoWebhookVerifier verifier, MercadoPagoClient client, AccessRequestService service) {
        this.verifier = verifier;
        this.client = client;
        this.service = service;
    }

    @PostMapping("/api/webhooks/mercado-pago")
    @ResponseStatus(HttpStatus.OK)
    public void receive(
            @RequestHeader(name = "x-signature", required = false) String signature,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestParam(name = "data.id", required = false) String dataId,
            @RequestBody Map<String, Object> event) {
        verifier.verify(signature, requestId, dataId);
        if (!(event.get("data") instanceof Map<?, ?> data) || data.get("id") == null
                || !dataId.equalsIgnoreCase(data.get("id").toString())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Webhook resource id does not match");
        }
        if ("payment".equals(event.get("type"))) {
            var payment = client.getPayment(dataId);
            if ("approved".equals(payment.status()) && "pix".equals(payment.method())) {
                service.confirmMercadoPagoPayment(payment.id(), "PIX", payment.externalReference(),
                        payment.amount(), payment.currency());
            }
        } else if ("subscription_authorized_payment".equals(event.get("type"))) {
            var payment = client.getSubscriptionPayment(dataId);
            if ("approved".equals(payment.status())) {
                service.confirmMercadoPagoPayment(payment.subscriptionId(), "CREDIT_CARD", null,
                        payment.amount(), payment.currency());
            }
        }
    }
}
