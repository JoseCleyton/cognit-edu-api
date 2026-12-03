package com.cognit.edu.tenant;

import java.util.regex.Pattern;

public final class TenantContext {

    public static final String DEFAULT_TENANT = "public";
    private static final Pattern VALID_TENANT = Pattern.compile("^[a-z][a-z0-9_]{0,62}$");
    private static final String MASTER_SCHEMA = "cognitedu_master";
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void setTenantId(String tenantId) {
        validateTenantId(tenantId);
        CURRENT.set(tenantId);
    }

    public static void validateTenantId(String tenantId) {
        if (tenantId == null
                || !VALID_TENANT.matcher(tenantId).matches()
                || DEFAULT_TENANT.equals(tenantId)
                || MASTER_SCHEMA.equals(tenantId)) {
            throw new IllegalArgumentException("Invalid tenant identifier");
        }
    }

    public static String getTenantId() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
