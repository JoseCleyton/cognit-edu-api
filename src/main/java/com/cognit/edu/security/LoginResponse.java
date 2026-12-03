package com.cognit.edu.security;

import com.cognit.edu.master.AccessRole;
import java.util.UUID;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserSummary user) {

    public record UserSummary(
            UUID id,
            String name,
            AccessRole role,
            UUID networkId,
            String networkName,
            UUID tenantId,
            String schoolName) {
    }
}
