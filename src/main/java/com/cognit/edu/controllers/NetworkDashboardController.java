package com.cognit.edu.controllers;

import com.cognit.edu.service.NetworkDashboardConsolidationService;
import com.cognit.edu.service.NetworkDashboardService;
import com.cognit.edu.service.NetworkDashboardService.DashboardResponse;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/network/dashboard")
@PreAuthorize("hasRole('GESTOR')")
public class NetworkDashboardController {

    private final NetworkDashboardService dashboardService;
    private final NetworkDashboardConsolidationService consolidationService;

    public NetworkDashboardController(
            NetworkDashboardService dashboardService, NetworkDashboardConsolidationService consolidationService) {
        this.dashboardService = dashboardService;
        this.consolidationService = consolidationService;
    }

    @GetMapping
    public DashboardResponse getDashboard(@AuthenticationPrincipal Jwt jwt) {
        return dashboardService.getSnapshot(networkId(jwt));
    }

    @PostMapping("/refresh")
    public DashboardResponse refresh(@AuthenticationPrincipal Jwt jwt) {
        UUID networkId = networkId(jwt);
        consolidationService.consolidate(networkId);
        return dashboardService.getSnapshot(networkId);
    }

    private static UUID networkId(Jwt jwt) {
        String networkId = jwt.getClaimAsString("network_id");
        try {
            return UUID.fromString(networkId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The authenticated user has no network scope");
        }
    }
}
