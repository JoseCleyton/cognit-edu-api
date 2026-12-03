package com.cognit.edu.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class MercadoPagoWebhookVerifierTest {

    private static final String SIGNATURE =
            "ts=1704908010,v1=cb7a6eab2ab62824bd2556afaaa212c14639b2f99e5ba1860d000fe193cdbbca";

    @Test
    void acceptsValidSignatureAndNormalizesResourceId() {
        new MercadoPagoWebhookVerifier("test-secret").verify(SIGNATURE, "req-123", "ABC123");
    }

    @Test
    void rejectsTamperedAndAmbiguousSignatures() {
        var verifier = new MercadoPagoWebhookVerifier("test-secret");
        var tampered = assertThrows(ResponseStatusException.class,
                () -> verifier.verify(SIGNATURE, "req-123", "other-id"));
        assertEquals(HttpStatus.UNAUTHORIZED, tampered.getStatusCode());
        var duplicate = assertThrows(ResponseStatusException.class,
                () -> verifier.verify(SIGNATURE + ",ts=1704908010", "req-123", "ABC123"));
        assertEquals(HttpStatus.UNAUTHORIZED, duplicate.getStatusCode());
    }

    @Test
    void rejectsRequestsWhenSecretIsNotConfigured() {
        var exception = assertThrows(ResponseStatusException.class,
                () -> new MercadoPagoWebhookVerifier("").verify(SIGNATURE, "req-123", "ABC123"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }
}
