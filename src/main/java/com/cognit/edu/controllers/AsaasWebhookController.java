package com.cognit.edu.controllers;

import com.cognit.edu.domain.dto.AccessRequestDtos.AsaasWebhook;
import com.cognit.edu.service.AccessRequestService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AsaasWebhookController {

    private final AccessRequestService service;

    public AsaasWebhookController(AccessRequestService service) {
        this.service = service;
    }

    @PostMapping("/api/webhooks/asaas")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void receive(
            @RequestHeader(name = "asaas-access-token", required = false) String token,
            @RequestBody AsaasWebhook event) {
        service.handleAsaasWebhook(token, event);
    }
}
