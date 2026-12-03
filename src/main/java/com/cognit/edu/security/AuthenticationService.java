package com.cognit.edu.security;

import com.cognit.edu.master.AccessRole;
import com.cognit.edu.master.MasterUser;
import com.cognit.edu.master.MasterUserRepository;
import com.cognit.edu.service.LicenseAccessService;
import com.cognit.edu.tenant.TenantContext;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {

    private final MasterUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokenService;
    private final LicenseAccessService licenseAccess;
    private final String dummyPasswordHash;

    public AuthenticationService(
            MasterUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenService tokenService,
            LicenseAccessService licenseAccess) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.licenseAccess = licenseAccess;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BadCredentialsException("Invalid email or password");
        }

        String email = request.email().trim().toLowerCase(Locale.ROOT);
        MasterUser user = userRepository.findByEmail(email).orElse(null);
        String passwordHash = user == null ? dummyPasswordHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);
        if (user == null || !user.isActive() || !passwordMatches) {
            throw new BadCredentialsException("Invalid email or password");
        }

        validateAccountScope(user);
        if (licenseAccess.isEnforcementEnabled() && user.getRole() != AccessRole.MASTER_ADMIN
                && !(user.getRole() == AccessRole.GESTOR
                        ? licenseAccess.hasNetworkAccess(user.getNetwork().getId())
                        : licenseAccess.hasTenantAccess(user.getTenant().getSchemaName()))) {
            throw new AuthenticationServiceException("The license is not active");
        }
        JwtTokenService.IssuedToken token = tokenService.issue(user);
        return new LoginResponse(
                token.value(),
                "Bearer",
                token.lifetime().toSeconds(),
                new LoginResponse.UserSummary(
                        user.getId(),
                        user.getFullName(),
                        user.getRole(),
                        user.getNetwork() == null ? null : user.getNetwork().getId(),
                        user.getNetwork() == null ? null : user.getNetwork().getName(),
                        user.getTenant() == null ? null : user.getTenant().getId(),
                        user.getTenant() == null ? null : user.getTenant().getName()));
    }

    private void validateAccountScope(MasterUser user) {
        AccessRole role = user.getRole();
        if (role == AccessRole.MASTER_ADMIN) {
            if (user.getNetwork() != null || user.getTenant() != null) {
                throw new AuthenticationServiceException("Invalid master administrator configuration");
            }
            return;
        }

        if (role == AccessRole.GESTOR) {
            if (user.getNetwork() == null || !user.getNetwork().isActive() || user.getTenant() != null) {
                throw new AuthenticationServiceException("Network manager cannot be linked to a single tenant");
            }
            return;
        }

        if (user.getTenant() == null || !user.getTenant().isActive()) {
            throw new AuthenticationServiceException("User has no valid active tenant");
        }
        if (user.getTenant().getNetwork() == null) {
            if (user.getNetwork() != null) {
                throw new AuthenticationServiceException("Standalone tenant user cannot be linked to a network");
            }
        } else if (user.getNetwork() == null
                || !user.getNetwork().isActive()
                || !user.getTenant().getNetwork().getId().equals(user.getNetwork().getId())) {
            throw new AuthenticationServiceException("User is linked to an invalid active network");
        }

        try {
            TenantContext.validateTenantId(user.getTenant().getSchemaName());
        } catch (IllegalArgumentException exception) {
            throw new AuthenticationServiceException("User is linked to an invalid tenant", exception);
        }
    }
}
