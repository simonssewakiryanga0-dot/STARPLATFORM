package com.starplatform.security;

import java.util.UUID;

/**
 * Thread-local carrier for the VERIFIED tenant context of the active HTTP request.
 * Populated strictly from verified JWT / database membership, never blindly from
 * untrusted frontend headers, and always cleared at the end of every request.
 */
public final class TenantContext {

    public record ContextData(UUID institutionId, UUID userId, boolean superAdmin) {
    }

    private static final ThreadLocal<ContextData> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(UUID institutionId, UUID userId, boolean superAdmin) {
        CURRENT.set(new ContextData(institutionId, userId, superAdmin));
    }

    public static ContextData get() {
        return CURRENT.get();
    }

    public static UUID getInstitutionId() {
        ContextData data = CURRENT.get();
        return data != null ? data.institutionId() : null;
    }

    public static UUID getUserId() {
        ContextData data = CURRENT.get();
        return data != null ? data.userId() : null;
    }

    public static boolean isSuperAdmin() {
        ContextData data = CURRENT.get();
        return data != null && data.superAdmin();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
