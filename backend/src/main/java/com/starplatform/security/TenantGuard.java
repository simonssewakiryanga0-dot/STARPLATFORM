package com.starplatform.security;

import com.starplatform.common.exception.ForbiddenException;

import java.util.UUID;

/**
 * Shared guard guaranteeing every institutional operation resolves its tenant ID strictly
 * from the verified authentication / TenantContext (never from untrusted request bodies).
 */
public final class TenantGuard {

    private TenantGuard() {
    }

    public static UUID requireInstitutionId(StarPrincipal principal) {
        UUID ctxId = TenantContext.getInstitutionId();
        UUID resolved = ctxId != null ? ctxId : (principal != null ? principal.institutionId() : null);
        if (resolved == null) {
            throw new ForbiddenException("Active institution context is required for this operation");
        }
        if (principal != null && !principal.superAdmin() && !resolved.equals(principal.institutionId())) {
            throw new ForbiddenException("Cross-institution operation denied");
        }
        return resolved;
    }
}
