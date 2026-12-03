package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestPage;
import com.cognit.edu.domain.dto.AccessRequestDtos.CheckoutResult;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateAccessRequest;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateCheckout;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreatedAccessRequest;
import com.cognit.edu.domain.dto.AccessRequestDtos.PublicRequestStatus;
import com.cognit.edu.service.AccessRequestService;
import com.cognit.edu.service.MercadoPagoCheckoutService;
import com.cognit.edu.service.PaymentStatusService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AccessRequestController {

    private final AccessRequestService service;
    private final MercadoPagoCheckoutService checkoutService;
    private final PaymentStatusService paymentStatus;

    public AccessRequestController(AccessRequestService service, MercadoPagoCheckoutService checkoutService,
            PaymentStatusService paymentStatus) {
        this.service = service;
        this.checkoutService = checkoutService;
        this.paymentStatus = paymentStatus;
    }

    @PostMapping("/api/access-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedAccessRequest create(@Valid @RequestBody CreateAccessRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.create(request);
    }

    @PostMapping("/api/access-requests/{id}/checkout")
    public CheckoutResult checkout(
            @PathVariable("id") java.util.UUID id,
            @Valid @RequestBody CreateCheckout request) {
        return checkoutService.createCheckout(id, request);
    }

    @GetMapping("/api/access-requests/{id}/status")
    public PublicRequestStatus publicStatus(@PathVariable("id") java.util.UUID id, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.getPublicStatus(id);
    }

    @PostMapping("/api/access-requests/{id}/verify-payment")
    public PublicRequestStatus verifyPayment(@PathVariable("id") java.util.UUID id, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return paymentStatus.refresh(id);
    }

    @GetMapping("/api/admin/access-requests")
    @PreAuthorize("hasRole('MASTER_ADMIN')")
    public AccessRequestPage list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "25") int size) {
        return service.list(page, size);
    }
}
