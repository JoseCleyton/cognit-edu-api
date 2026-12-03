package com.cognit.edu.service;

import com.cognit.edu.domain.dto.AccessRequestDtos.PublicRequestStatus;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.payment.Payment;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentStatusService {

    private final JdbcTemplate jdbc;
    private final MercadoPagoClient mercadoPago;
    private final AccessRequestService requests;
    private final PaymentClient payments;
    private final String accessToken;

    @Autowired
    public PaymentStatusService(JdbcTemplate jdbc, MercadoPagoClient mercadoPago,
            AccessRequestService requests, @Value("${mercado-pago.access-token:}") String accessToken) {
        this(jdbc, mercadoPago, requests, accessToken, new PaymentClient());
    }

    PaymentStatusService(JdbcTemplate jdbc, MercadoPagoClient mercadoPago,
            AccessRequestService requests, String accessToken, PaymentClient payments) {
        this.jdbc = jdbc;
        this.mercadoPago = mercadoPago;
        this.requests = requests;
        this.accessToken = accessToken;
        this.payments = payments;
    }

    public PublicRequestStatus refresh(UUID requestId) {
        Checkout checkout = checkout(requestId);
        if (!"PAID".equals(checkout.status()) && "CHECKOUT_PRO".equals(checkout.method())
                && checkout.preferenceId() != null) {
            for (String id : mercadoPago.getPaymentIdsByReference(requestId)) {
                Payment payment = fetchPayment(id);
                if (!requestId.toString().equals(payment.getExternalReference())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match the access request");
                }
                if ("approved".equals(payment.getStatus())) {
                    requests.confirmCheckoutProPayment(requestId, id, payment.getStatus(),
                            payment.getTransactionAmount(), payment.getCurrencyId());
                    break;
                }
            }
        } else if (checkout.id() != null && !"PAID".equals(checkout.status())) {
            for (String id : paymentIds(checkout)) {
                PaymentStatus result = fetchAndConfirm(id, requestId, checkout);
                if ("approved".equals(result.status())) {
                    break;
                }
            }
        } else if ("PAYMENT_PENDING".equals(checkout.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout requires reconciliation");
        }
        return requests.getPublicStatus(requestId);
    }

    public PaymentStatus get(String paymentId, UUID requestId) {
        Checkout checkout = checkout(requestId);
        if (checkout.id() == null || !paymentIds(checkout).contains(paymentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment does not belong to this request");
        }
        return fetchAndConfirm(paymentId, requestId, checkout);
    }

    public PaymentStatus confirmPreference(String paymentId, UUID requestId) {
        boolean exists = !jdbc.query("""
                SELECT 1 FROM cognitedu_master.access_request
                WHERE id = ? AND payment_method = 'CHECKOUT_PRO' AND mercado_pago_preference_id IS NOT NULL""",
                (rs, row) -> rs.getInt(1), requestId).isEmpty();
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown checkout preference");
        }
        Payment payment = fetchPayment(paymentId);
        if (!requestId.toString().equals(payment.getExternalReference())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match the access request");
        }
        requests.confirmCheckoutProPayment(requestId, paymentId, payment.getStatus(),
                payment.getTransactionAmount(), payment.getCurrencyId());
        return new PaymentStatus(paymentId, payment.getStatus());
    }

    private Checkout checkout(UUID requestId) {
        return jdbc.query("""
                SELECT mercado_pago_checkout_id, mercado_pago_preference_id, payment_method, status
                FROM cognitedu_master.access_request WHERE id = ?""",
                (rs, row) -> new Checkout(rs.getString("mercado_pago_checkout_id"), rs.getString("mercado_pago_preference_id"),
                        rs.getString("payment_method"), rs.getString("status")), requestId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Access request not found"));
    }

    private List<String> paymentIds(Checkout checkout) {
        if ("PIX".equals(checkout.method())) {
            return List.of(checkout.id());
        }
        if ("CREDIT_CARD".equals(checkout.method())) {
            return mercadoPago.getSubscriptionPaymentIds(checkout.id());
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Unsupported payment method");
    }

    private PaymentStatus fetchAndConfirm(String paymentId, UUID requestId, Checkout checkout) {
        Payment payment = fetchPayment(paymentId);
        if ("PIX".equals(checkout.method())
                && (!"pix".equals(payment.getPaymentMethodId())
                        || !requestId.toString().equals(payment.getExternalReference()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match the access request");
        }
        if ("approved".equals(payment.getStatus())) {
            requests.confirmMercadoPagoPayment(checkout.id(), checkout.method(),
                    "PIX".equals(checkout.method()) ? payment.getExternalReference() : null,
                    payment.getTransactionAmount(), payment.getCurrencyId());
        }
        return new PaymentStatus(paymentId, payment.getStatus());
    }

    private Payment fetchPayment(String paymentId) {
        mercadoPago.requireAccessToken();
        long id;
        try {
            id = Long.parseLong(paymentId);
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment id", exception);
        }
        if (id <= 0 || !Long.toString(id).equals(paymentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment id");
        }
        Payment payment;
        try {
            payment = payments.get(id, MPRequestOptions.builder().accessToken(accessToken).build());
        } catch (MPException | MPApiException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago could not retrieve the payment",
                    exception);
        }
        if (payment == null || payment.getId() == null || payment.getId() != id
                || payment.getStatus() == null || payment.getTransactionAmount() == null
                || payment.getCurrencyId() == null || payment.getPaymentMethodId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago returned an invalid payment");
        }
        return payment;
    }

    private record Checkout(String id, String preferenceId, String method, String status) {}

    public record PaymentStatus(String paymentId, String status) {}
}
