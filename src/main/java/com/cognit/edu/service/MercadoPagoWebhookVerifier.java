package com.cognit.edu.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class MercadoPagoWebhookVerifier {

    private final String secret;

    public MercadoPagoWebhookVerifier(@Value("${mercado-pago.webhook-secret:}") String secret) {
        this.secret = secret;
    }

    public void verify(String signature, String requestId, String dataId) {
        if (secret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Mercado Pago webhook is not configured");
        }
        if (signature == null || requestId == null || requestId.isBlank() || dataId == null || dataId.isBlank()) {
            throw invalidSignature();
        }
        String timestamp = null;
        String hash = null;
        for (String part : signature.split(",")) {
            String[] entry = part.trim().split("=", 2);
            if (entry.length != 2) {
                throw invalidSignature();
            }
            if ("ts".equals(entry[0])) {
                if (timestamp != null) {
                    throw invalidSignature();
                }
                timestamp = entry[1];
            } else if ("v1".equals(entry[0])) {
                if (hash != null) {
                    throw invalidSignature();
                }
                hash = entry[1];
            }
        }
        if (timestamp == null || !timestamp.matches("[0-9]+")
                || hash == null || !hash.matches("[0-9a-fA-F]{64}")) {
            throw invalidSignature();
        }
        String manifest = "id:" + dataId.toLowerCase(Locale.ROOT)
                + ";request-id:" + requestId + ";ts:" + timestamp + ";";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(hash))) {
                throw invalidSignature();
            }
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }

    private ResponseStatusException invalidSignature() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Mercado Pago webhook signature");
    }
}
