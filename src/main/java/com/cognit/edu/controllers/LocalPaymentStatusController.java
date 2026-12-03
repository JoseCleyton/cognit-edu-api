package com.cognit.edu.controllers;

import com.cognit.edu.service.PaymentStatusService;
import com.cognit.edu.service.PaymentStatusService.PaymentStatus;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("local")
public class LocalPaymentStatusController {
    private final PaymentStatusService service;

    public LocalPaymentStatusController(PaymentStatusService service) {
        this.service = service;
    }

    @GetMapping("/api/pagamentos/{paymentId}")
    public PaymentStatus get(@PathVariable String paymentId, @RequestParam UUID requestId,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.get(paymentId, requestId);
    }

    @PostMapping("/api/pagamentos/{paymentId}/confirmar")
    public PaymentStatus confirm(@PathVariable String paymentId, @RequestParam UUID requestId,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.confirmPreference(paymentId, requestId);
    }
}
