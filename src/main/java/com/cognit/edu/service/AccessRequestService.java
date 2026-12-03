package com.cognit.edu.service;

import com.cognit.edu.config.DatabaseInitializer;
import com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestPage;
import com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestStatus;
import com.cognit.edu.domain.dto.AccessRequestDtos.AccessRequestSummary;
import com.cognit.edu.domain.dto.AccessRequestDtos.AsaasWebhook;
import com.cognit.edu.domain.dto.AccessRequestDtos.BillingPeriod;
import com.cognit.edu.domain.dto.AccessRequestDtos.CheckoutResult;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateAccessRequest;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreateCheckout;
import com.cognit.edu.domain.dto.AccessRequestDtos.CreatedAccessRequest;
import com.cognit.edu.domain.dto.AccessRequestDtos.PaymentStatus;
import com.cognit.edu.domain.dto.AccessRequestDtos.PublicRequestStatus;
import com.cognit.edu.domain.dto.LicensePricingDtos.LicensePricing;
import com.cognit.edu.master.AccessRole;
import com.cognit.edu.master.LicenseType;
import com.cognit.edu.service.AsaasCheckoutClient.PixAutomaticResult;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.sql.Timestamp;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccessRequestService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern TAX_ID_DIGITS = Pattern.compile("^\\d{11}$|^\\d{14}$");
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final RowMapper<AccessRequestSummary> SUMMARY_MAPPER = (rs, row) -> new AccessRequestSummary(
            rs.getObject("id", UUID.class),
            LicenseType.valueOf(rs.getString("license_type")),
            BillingPeriod.valueOf(rs.getString("billing_period")),
            rs.getString("applicant_name"),
            rs.getString("email"),
            rs.getString("phone"),
            rs.getString("address"),
            rs.getString("occupation"),
            rs.getString("tax_id"),
            rs.getString("organization_name"),
            AccessRequestStatus.valueOf(rs.getString("status")),
            PaymentStatus.valueOf(rs.getString("payment_status")),
            rs.getString("payment_method") == null ? null
                    : com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod.valueOf(rs.getString("payment_method")),
            (Long) rs.getObject("price_cents"),
            rs.getString("asaas_checkout_id"),
            rs.getObject("provisioned_user_id", UUID.class),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbc;
    private final LicensePricingService pricingService;
    private final AsaasCheckoutClient asaas;
    private final PasswordEncoder passwordEncoder;
    private final DatabaseInitializer databaseInitializer;
    private final ApplicationEventPublisher events;
    private final String appPublicUrl;
    private final String webhookToken;

    public AccessRequestService(
            JdbcTemplate jdbc,
            LicensePricingService pricingService,
            AsaasCheckoutClient asaas,
            PasswordEncoder passwordEncoder,
            DatabaseInitializer databaseInitializer,
            ApplicationEventPublisher events,
            @Value("${app.public-url:http://localhost:4200}") String appPublicUrl,
            @Value("${asaas.webhook-token:}") String webhookToken) {
        this.jdbc = jdbc;
        this.pricingService = pricingService;
        this.asaas = asaas;
        this.passwordEncoder = passwordEncoder;
        this.databaseInitializer = databaseInitializer;
        this.events = events;
        this.appPublicUrl = appPublicUrl.replaceAll("/$", "");
        this.webhookToken = webhookToken;
    }

    @Transactional
    public CreatedAccessRequest create(CreateAccessRequest request) {
        if (request == null || !request.contactConsent()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Contact consent is required");
        }
        String taxId = digits(request.taxId());
        if (taxId == null || !TAX_ID_DIGITS.matcher(taxId).matches()
                || !isValidTaxId(taxId, request.licenseType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid CPF/CNPJ for the selected license");
        }
        String organization = request.organizationName() == null || request.organizationName().isBlank()
                ? request.applicantName().trim()
                : request.organizationName().trim();
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        String browserToken = randomToken();
        jdbc.update("""
                INSERT INTO cognitedu_master.access_request
                  (id, license_type, billing_period, applicant_name, email, phone, address, address_number,
                   complement, neighborhood, postal_code, occupation, tax_id, organization_name,
                   contact_consent_at, created_at, updated_at, browser_activation_token_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id,
                request.licenseType().name(),
                request.billingPeriod().name(),
                request.applicantName().trim(),
                request.email().trim().toLowerCase(Locale.ROOT),
                request.phone().trim(),
                request.address().trim(),
                request.addressNumber().trim(),
                request.complement() == null || request.complement().isBlank() ? null : request.complement().trim(),
                request.neighborhood().trim(),
                digits(request.postalCode()),
                request.occupation().trim(),
                taxId,
                organization,
                timestamp(now),
                timestamp(now),
                timestamp(now),
                sha256(browserToken));
        return new CreatedAccessRequest(id, AccessRequestStatus.REQUESTED, now, browserToken);
    }

    @Transactional
    public CheckoutResult createCheckout(UUID requestId, CreateCheckout request) {
        CheckoutDetails details = jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, tax_id,
                       address, address_number, complement, neighborhood, postal_code,
                       asaas_checkout_id, asaas_checkout_url, asaas_authorization_id,
                       asaas_qr_code_image, asaas_qr_code_payload, asaas_qr_code_expires_at,
                       payment_method, status, payment_status
                FROM cognitedu_master.access_request WHERE id = ? FOR UPDATE""",
                (rs, rowNum) -> new CheckoutDetails(
                        rs.getObject("id", UUID.class),
                        LicenseType.valueOf(rs.getString("license_type")),
                        BillingPeriod.valueOf(rs.getString("billing_period")),
                        rs.getString("applicant_name"),
                        rs.getString("email"),
                        rs.getString("phone"),
                        rs.getString("tax_id"),
                        new AsaasCheckoutClient.CustomerAddress(
                                rs.getString("address"),
                                rs.getString("address_number"),
                                rs.getString("complement"),
                                rs.getString("neighborhood"),
                                rs.getString("postal_code")),
                        rs.getString("asaas_checkout_id"),
                        rs.getString("asaas_checkout_url"),
                        rs.getString("asaas_authorization_id"),
                        rs.getString("asaas_qr_code_image"),
                        rs.getString("asaas_qr_code_payload"),
                        rs.getTimestamp("asaas_qr_code_expires_at") == null ? null
                                : rs.getTimestamp("asaas_qr_code_expires_at").toInstant(),
                        rs.getString("payment_method"),
                        AccessRequestStatus.valueOf(rs.getString("status")),
                        PaymentStatus.valueOf(rs.getString("payment_status"))),
                requestId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Access request not found"));
        if (details.status() == AccessRequestStatus.PAID) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This access request has already been paid");
        }
        if (details.paymentStatus() != PaymentStatus.FAILED && details.paymentMethod() != null) {
            if (!request.paymentMethod().name().equals(details.paymentMethod())
                    || request.billingPeriod() != details.billingPeriod()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A checkout already exists for this request");
            }
            if (details.authorizationId() != null) {
                return new CheckoutResult(details.authorizationId(), null, details.qrCodeImage(),
                        details.qrCodePayload(), details.qrCodeExpiresAt());
            }
            if (details.checkoutId() != null) {
                return new CheckoutResult(details.checkoutId(), details.checkoutUrl(), null, null, null);
            }
        }

        if (details.phone() == null
                || !details.phone().trim().matches(com.cognit.edu.domain.dto.AccessRequestDtos.PHONE_PATTERN)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A phone number with DDD is required");
        }

        if (details.checkoutId() != null || details.authorizationId() != null) {
            jdbc.update("""
                    UPDATE cognitedu_master.access_request
                    SET asaas_checkout_id = NULL, asaas_checkout_url = NULL, asaas_authorization_id = NULL,
                        asaas_qr_code_image = NULL, asaas_qr_code_payload = NULL,
                        asaas_qr_code_expires_at = NULL, asaas_subscription_id = NULL,
                        payment_method = NULL, price_cents = NULL,
                        status = 'REQUESTED', payment_status = 'NOT_STARTED'
                    WHERE id = ?""", requestId);
        }
        LicensePricing pricing = pricingService.get();
        long amountCents = toCents(request.billingPeriod() == BillingPeriod.MONTHLY
                ? pricing.monthlyPrice()
                : pricing.annualPrice());
        if (request.paymentMethod() == com.cognit.edu.domain.dto.AccessRequestDtos.PaymentMethod.PIX_AUTOMATIC) {
            PixAutomaticResult pix = asaas.createPixAutomatic(
                    requestId, request.billingPeriod(), details.applicantName(), details.email(),
                    details.phone(), details.taxId(), details.address(), amountCents);
            jdbc.update("""
                    UPDATE cognitedu_master.access_request
                    SET status = 'PAYMENT_PENDING', payment_status = 'PENDING',
                        asaas_customer_id = ?, asaas_authorization_id = ?, asaas_subscription_id = ?,
                        asaas_qr_code_image = ?, asaas_qr_code_payload = ?, asaas_qr_code_expires_at = ?,
                        payment_method = ?, billing_period = ?, price_cents = ?, updated_at = now()
                    WHERE id = ?""",
                    pix.customerId(), pix.authorizationId(), pix.subscriptionId(), pix.qrCodeImage(),
                    pix.qrCodePayload(), timestamp(pix.expiresAt()), request.paymentMethod().name(),
                    request.billingPeriod().name(), amountCents, requestId);
            return new CheckoutResult(pix.authorizationId(), null, pix.qrCodeImage(),
                    pix.qrCodePayload(), pix.expiresAt());
        }
        CheckoutResult checkout = asaas.createCheckout(
                requestId,
                details.licenseType(),
                request.billingPeriod(),
                details.applicantName(),
                details.email(),
                details.phone(),
                details.taxId(),
                details.address(),
                request.paymentMethod(),
                amountCents,
                appPublicUrl);
        jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET status = 'PAYMENT_PENDING', payment_status = 'PENDING',
                    asaas_checkout_id = ?, asaas_checkout_url = ?, payment_method = ?, price_cents = ?,
                    billing_period = ?,
                    updated_at = now()
                WHERE id = ?""",
                checkout.checkoutId(), checkout.url(), request.paymentMethod().name(), amountCents,
                request.billingPeriod().name(), requestId);
        return checkout;
    }

    @Transactional
    public void handleAsaasWebhook(String presentedToken, AsaasWebhook event) {
        if (webhookToken.isBlank() || !MessageDigest.isEqual(
                webhookToken.getBytes(StandardCharsets.UTF_8),
                (presentedToken == null ? "" : presentedToken).getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Asaas webhook token");
        }
        if (event == null || event.id() == null || event.event() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Asaas webhook payload");
        }
        String checkoutId = event.checkout() == null ? null : event.checkout().id();
        String authorizationId = event.authorization() == null ? null : event.authorization().id();
        try {
            jdbc.update("""
                    INSERT INTO cognitedu_master.asaas_webhook_event (event_id, event_type, checkout_id)
                    VALUES (?, ?, ?)""", event.id(), event.event(),
                    checkoutId == null ? authorizationId : checkoutId);
        } catch (DuplicateKeyException duplicate) {
            return;
        }
        if ("PIX_AUTOMATIC_RECURRING_AUTHORIZATION_ACTIVATED".equals(event.event())) {
            if (authorizationId == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing Asaas authorization id");
            }
            if (event.authorization().subscriptionId() != null) {
                jdbc.update("""
                        UPDATE cognitedu_master.access_request SET asaas_subscription_id = ?, updated_at = now()
                        WHERE asaas_authorization_id = ?""", event.authorization().subscriptionId(), authorizationId);
            }
            activateRequest(getByAuthorization(authorizationId));
            return;
        }
        if ("PIX_AUTOMATIC_RECURRING_AUTHORIZATION_REFUSED".equals(event.event())
                || "PIX_AUTOMATIC_RECURRING_AUTHORIZATION_CANCELLED".equals(event.event())) {
            if (authorizationId != null) {
                jdbc.update("""
                        UPDATE cognitedu_master.access_request
                        SET payment_status = 'FAILED', updated_at = now()
                        WHERE asaas_authorization_id = ? AND provisioned_user_id IS NULL""", authorizationId);
            }
            return;
        }
        if ("CHECKOUT_CANCELED".equals(event.event()) || "CHECKOUT_EXPIRED".equals(event.event())) {
            if (checkoutId != null) {
                jdbc.update("""
                        UPDATE cognitedu_master.access_request
                        SET payment_status = 'FAILED', updated_at = now()
                        WHERE asaas_checkout_id = ? AND payment_status = 'PENDING'""", checkoutId);
            }
            return;
        }
        if (!"CHECKOUT_PAID".equals(event.event())) {
            return;
        }
        if (checkoutId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing Asaas checkout id");
        }
        activateRequest(getByCheckout(checkoutId));
    }

    @Transactional
    public void confirmMercadoPagoPayment(String checkoutId, String method, String reference,
                                          java.math.BigDecimal amount, String currency) {
        record MercadoPagoRequest(PaidRequest request, Long priceCents) {}
        MercadoPagoRequest details = jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, organization_name, tax_id,
                       provisioned_user_id, price_cents
                FROM cognitedu_master.access_request
                WHERE mercado_pago_checkout_id = ? AND payment_method = ? FOR UPDATE""",
                (rs, row) -> new MercadoPagoRequest(
                        new PaidRequest(
                                rs.getObject("id", UUID.class),
                                LicenseType.valueOf(rs.getString("license_type")),
                                BillingPeriod.valueOf(rs.getString("billing_period")),
                                rs.getString("applicant_name"), rs.getString("email"), rs.getString("phone"),
                                rs.getString("organization_name"), rs.getString("tax_id"),
                                rs.getObject("provisioned_user_id", UUID.class)),
                        (Long) rs.getObject("price_cents")),
                checkoutId, method).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown Mercado Pago checkout"));
        if ((reference != null && !details.request().id().toString().equals(reference))
                || !"BRL".equals(currency) || details.priceCents() == null
                || amount.compareTo(java.math.BigDecimal.valueOf(details.priceCents(), 2)) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match the access request");
        }
        activateRequest(details.request());
    }

    @Transactional
    public void confirmCheckoutProPayment(UUID requestId, String paymentId, String providerStatus,
                                          java.math.BigDecimal amount, String currency) {
        record CheckoutProRequest(PaidRequest request, Long priceCents, String paidPaymentId) {}
        CheckoutProRequest details = jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, organization_name, tax_id,
                       provisioned_user_id, price_cents, mercado_pago_paid_payment_id
                FROM cognitedu_master.access_request
                WHERE id = ? AND payment_method = 'CHECKOUT_PRO' AND mercado_pago_preference_id IS NOT NULL
                FOR UPDATE""",
                (rs, row) -> new CheckoutProRequest(new PaidRequest(
                        rs.getObject("id", UUID.class), LicenseType.valueOf(rs.getString("license_type")),
                        BillingPeriod.valueOf(rs.getString("billing_period")), rs.getString("applicant_name"),
                        rs.getString("email"), rs.getString("phone"), rs.getString("organization_name"),
                        rs.getString("tax_id"), rs.getObject("provisioned_user_id", UUID.class)),
                        (Long) rs.getObject("price_cents"), rs.getString("mercado_pago_paid_payment_id")),
                requestId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown checkout preference"));
        if (!"BRL".equals(currency) || details.priceCents() == null || amount == null
                || amount.compareTo(java.math.BigDecimal.valueOf(details.priceCents(), 2)) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment does not match the access request");
        }
        if (details.request().provisionedUserId() != null) {
            if (!paymentId.equals(details.paidPaymentId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A different payment was already confirmed");
            }
            return;
        }
        if ("approved".equals(providerStatus)) {
            jdbc.update("""
                    UPDATE cognitedu_master.access_request
                    SET mercado_pago_paid_payment_id = ?, updated_at = now() WHERE id = ?""", paymentId, requestId);
            activateRequest(details.request());
        } else {
            String paymentStatus = switch (providerStatus) {
                case "pending", "in_process", "in_mediation" -> "PENDING";
                case "rejected", "cancelled" -> "FAILED";
                default -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Unsupported payment status");
            };
            jdbc.update("""
                    UPDATE cognitedu_master.access_request
                    SET payment_status = ?, updated_at = now() WHERE id = ?""", paymentStatus, requestId);
        }
    }

    private PaidRequest getByCheckout(String checkoutId) {
        return jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, organization_name, tax_id,
                       provisioned_user_id
                FROM cognitedu_master.access_request
                WHERE asaas_checkout_id = ? FOR UPDATE""",
                (rs, rowNum) -> new PaidRequest(
                        rs.getObject("id", UUID.class),
                        LicenseType.valueOf(rs.getString("license_type")),
                        BillingPeriod.valueOf(rs.getString("billing_period")),
                        rs.getString("applicant_name"),
                        rs.getString("email"),
                        rs.getString("phone"),
                        rs.getString("organization_name"),
                        rs.getString("tax_id"),
                        rs.getObject("provisioned_user_id", UUID.class)),
                checkoutId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown Asaas checkout"));
    }

    private PaidRequest getByAuthorization(String authorizationId) {
        return jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, organization_name, tax_id,
                       provisioned_user_id
                FROM cognitedu_master.access_request
                WHERE asaas_authorization_id = ? FOR UPDATE""",
                (rs, rowNum) -> new PaidRequest(
                        rs.getObject("id", UUID.class),
                        LicenseType.valueOf(rs.getString("license_type")),
                        BillingPeriod.valueOf(rs.getString("billing_period")),
                        rs.getString("applicant_name"),
                        rs.getString("email"),
                        rs.getString("phone"),
                        rs.getString("organization_name"),
                        rs.getString("tax_id"),
                        rs.getObject("provisioned_user_id", UUID.class)),
                authorizationId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown Asaas authorization"));
    }

    private void activateRequest(PaidRequest request) {
        if (request.provisionedUserId() != null) {
            return;
        }

        Instant now = Instant.now();
        LocalDate expiresOn = LocalDate.now(BUSINESS_ZONE).plus(
                1, request.billingPeriod() == BillingPeriod.MONTHLY ? ChronoUnit.MONTHS : ChronoUnit.YEARS);
        UUID networkId = null;
        UUID tenantId = null;
        if (request.licenseType() == LicenseType.NETWORK) {
            networkId = UUID.randomUUID();
            jdbc.update("INSERT INTO cognitedu_master.network (id, name, active) VALUES (?, ?, TRUE)",
                    networkId, request.organizationName());
        } else {
            tenantId = UUID.randomUUID();
            String schemaName = "cliente_" + request.id().toString().replace("-", "");
            jdbc.update("""
                    INSERT INTO cognitedu_master.tenant (id, schema_name, name, active, network_id)
                    VALUES (?, ?, ?, TRUE, NULL)""", tenantId, schemaName, request.organizationName());
            databaseInitializer.initializeTenant(schemaName);
            jdbc.update("INSERT INTO " + schemaName + ".school (id, name, active) VALUES (?, ?, TRUE)",
                    UUID.randomUUID(), request.organizationName());
        }

        String loginName = switch (request.licenseType()) {
            case INDIVIDUAL -> request.applicantName();
            case SCHOOL -> request.applicantName().strip().split("\\s+", 2)[0] + "_" + request.organizationName();
            case NETWORK -> request.organizationName();
        };
        String login = uniqueLogin(loginAlias(loginName));
        UUID userId = UUID.randomUUID();
        AccessRole role = switch (request.licenseType()) {
            case NETWORK -> AccessRole.GESTOR;
            case SCHOOL -> AccessRole.SECRETARIO;
            case INDIVIDUAL -> AccessRole.PROFESSOR;
        };
        jdbc.update("""
                INSERT INTO cognitedu_master.app_user
                  (id, email, password_hash, full_name, role, active, network_id, tenant_id)
                VALUES (?, ?, ?, ?, ?, TRUE, ?, ?)""",
                userId,
                login,
                passwordEncoder.encode(randomToken()),
                request.applicantName(),
                role.name(),
                networkId,
                tenantId);
        jdbc.update("""
                INSERT INTO cognitedu_master.license
                  (id, license_type, status, network_id, tenant_id, created_at, expires_on,
                   manually_granted, updated_at, updated_by)
                VALUES (?, ?, 'ACTIVE', ?, ?, ?, ?, FALSE, ?, NULL)""",
                UUID.randomUUID(),
                request.licenseType().name(),
                networkId,
                tenantId,
                timestamp(now),
                expiresOn,
                timestamp(now));

        String setupToken = randomToken();
        jdbc.update("""
                INSERT INTO cognitedu_master.password_setup_token (token_hash, user_id, expires_at)
                VALUES (?, ?, ?)""", sha256(setupToken), userId, timestamp(now.plus(24, ChronoUnit.HOURS)));
        jdbc.update("""
                INSERT INTO cognitedu_master.password_setup_token (token_hash, user_id, expires_at)
                SELECT browser_activation_token_hash, ?, ?
                FROM cognitedu_master.access_request
                WHERE id = ? AND browser_activation_token_hash IS NOT NULL""",
                userId, timestamp(now.plus(24, ChronoUnit.HOURS)), request.id());
        jdbc.update("""
                UPDATE cognitedu_master.access_request
                SET status = 'PAID', payment_status = 'RECEIVED', payment_confirmed_at = ?,
                    provisioned_user_id = ?, updated_at = ?
                WHERE id = ?""", timestamp(now), userId, timestamp(now), request.id());
        events.publishEvent(new ActivationEmailSender.ActivationEmail(
                request.id(), request.applicantName(), request.email(), login, setupToken));
    }

    @Transactional(readOnly = true)
    public PublicRequestStatus getPublicStatus(UUID requestId) {
        return jdbc.query("""
                SELECT status, payment_status FROM cognitedu_master.access_request WHERE id = ?""",
                (rs, rowNum) -> new PublicRequestStatus(
                        AccessRequestStatus.valueOf(rs.getString("status")),
                        PaymentStatus.valueOf(rs.getString("payment_status"))), requestId)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Access request not found"));
    }

    @Transactional(readOnly = true)
    public AccessRequestPage list(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid access request pagination");
        }
        List<AccessRequestSummary> requests = jdbc.query("""
                SELECT id, license_type, billing_period, applicant_name, email, phone, address, occupation, tax_id,
                       organization_name, status, payment_status, payment_method, price_cents, asaas_checkout_id,
                       provisioned_user_id, created_at, updated_at
                FROM cognitedu_master.access_request
                ORDER BY created_at DESC, id ASC
                LIMIT ? OFFSET ?""",
                SUMMARY_MAPPER, size + 1, (long) page * size);
        boolean hasNext = requests.size() > size;
        if (hasNext) {
            requests = requests.subList(0, size);
        }
        return new AccessRequestPage(requests, page, size, hasNext);
    }

    private String uniqueLogin(String base) {
        String login = base;
        int suffix = 2;
        while (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM cognitedu_master.app_user WHERE email = ?)",
                Boolean.class, login))) {
            String localPart = base.substring(0, base.indexOf('@'));
            login = localPart + suffix++ + "@cognit-edu";
        }

        return login;
    }

    @Transactional
    public String setInitialPassword(String token, String password) {
        if (token == null || token.length() > 200 || password == null
                || password.getBytes(StandardCharsets.UTF_8).length < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid setup token or password");
        }
        String tokenHash = sha256(token);
        record User(UUID id, String login) {}
        User user = jdbc.query("""
                SELECT u.id, u.email FROM cognitedu_master.app_user u
                JOIN cognitedu_master.password_setup_token t ON t.user_id = u.id
                WHERE t.token_hash = ? FOR UPDATE OF u""",
                (rs, rowNum) -> new User(rs.getObject("id", UUID.class), rs.getString("email")), tokenHash)
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE, "Setup link is invalid or expired"));
        boolean valid = !jdbc.query("""
                SELECT 1 FROM cognitedu_master.password_setup_token
                WHERE token_hash = ? AND user_id = ? AND used_at IS NULL AND expires_at > now()
                FOR UPDATE""", (rs, rowNum) -> rs.getInt(1), tokenHash, user.id()).isEmpty();
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.GONE, "Setup link is invalid or expired");
        }
        jdbc.update("UPDATE cognitedu_master.app_user SET password_hash = ? WHERE id = ?",
                passwordEncoder.encode(password), user.id());
        jdbc.update("UPDATE cognitedu_master.password_setup_token SET used_at = now() WHERE user_id = ? AND used_at IS NULL",
                user.id());
        return user.login();
    }

    @Transactional(readOnly = true)
    public String getActivationLogin(String token) {
        if (token == null || token.isBlank() || token.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid setup token");
        }
        return jdbc.query("""
                SELECT u.email FROM cognitedu_master.app_user u
                JOIN cognitedu_master.password_setup_token t ON t.user_id = u.id
                WHERE t.token_hash = ? AND t.used_at IS NULL AND t.expires_at > now()""",
                (rs, rowNum) -> rs.getString("email"), sha256(token))
                .stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE, "Setup link is invalid or expired"));
    }

    private String loginAlias(String name) {
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (normalized.isBlank()) {
            normalized = "usuario";
        }
        return normalized.substring(0, Math.min(normalized.length(), 180)) + "@cognit-edu";
    }

    private String digits(String value) {
        return value == null ? null : value.replaceAll("\\D", "");
    }

    private boolean isValidTaxId(String taxId, LicenseType licenseType) {
        if (licenseType == LicenseType.INDIVIDUAL) {
            return isValidCpf(taxId);
        }
        return isValidCnpj(taxId);
    }

    private boolean isValidCpf(String cpf) {
        if (cpf.length() != 11 || cpf.chars().allMatch(digit -> digit == cpf.charAt(0))) {
            return false;
        }
        for (int position = 9; position < 11; position++) {
            int sum = 0;
            for (int index = 0; index < position; index++) {
                sum += (cpf.charAt(index) - '0') * (position + 1 - index);
            }
            int checkDigit = (sum * 10) % 11;
            if (checkDigit == 10) {
                checkDigit = 0;
            }
            if (checkDigit != cpf.charAt(position) - '0') {
                return false;
            }
        }
        return true;
    }

    private boolean isValidCnpj(String cnpj) {
        if (cnpj.length() != 14 || cnpj.chars().allMatch(digit -> digit == cnpj.charAt(0))) {
            return false;
        }
        for (int position = 12; position < 14; position++) {
            int sum = 0;
            for (int index = 0; index < position; index++) {
                int weight = ((position - 1 - index) % 8) + 2;
                sum += (cnpj.charAt(index) - '0') * weight;
            }
            int remainder = sum % 11;
            int checkDigit = remainder < 2 ? 0 : 11 - remainder;
            if (checkDigit != cnpj.charAt(position) - '0') {
                return false;
            }
        }
        return true;
    }

    private long toCents(java.math.BigDecimal price) {
        return price.movePointRight(2).longValueExact();
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private record CheckoutDetails(
            UUID id, LicenseType licenseType, BillingPeriod billingPeriod, String applicantName, String email,
            String phone, String taxId, AsaasCheckoutClient.CustomerAddress address, String checkoutId,
            String checkoutUrl, String authorizationId,
            String qrCodeImage, String qrCodePayload, Instant qrCodeExpiresAt, String paymentMethod,
            AccessRequestStatus status, PaymentStatus paymentStatus) {
    }

    private record PaidRequest(
            UUID id, LicenseType licenseType, BillingPeriod billingPeriod, String applicantName, String email,
            String phone, String organizationName, String taxId, UUID provisionedUserId) {
    }
}
