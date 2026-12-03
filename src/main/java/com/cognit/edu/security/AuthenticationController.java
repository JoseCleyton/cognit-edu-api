package com.cognit.edu.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.cognit.edu.service.AccessRequestService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthenticationController {

    private final AuthenticationService authenticationService;
    private final AccessRequestService accessRequestService;

    public AuthenticationController(
            AuthenticationService authenticationService,
            AccessRequestService accessRequestService) {
        this.authenticationService = authenticationService;
        this.accessRequestService = accessRequestService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authenticationService.login(request));
    }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activate(@Valid @RequestBody ActivateAccountRequest request) {
        accessRequestService.setInitialPassword(request.token(), request.password());
    }

    @PostMapping("/activate/browser")
    public ActivationResponse activateInBrowser(@Valid @RequestBody ActivateAccountRequest request,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return new ActivationResponse(accessRequestService.setInitialPassword(request.token(), request.password()));
    }

    @PostMapping("/activate/details")
    public ActivationResponse activationDetails(@Valid @RequestBody ActivationTokenRequest request,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return new ActivationResponse(accessRequestService.getActivationLogin(request.token()));
    }

    public record ActivationTokenRequest(@NotBlank @Size(max = 200) String token) {
    }

    public record ActivateAccountRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 12, max = 72) String password) {
    }

    public record ActivationResponse(String login) {
    }
}
