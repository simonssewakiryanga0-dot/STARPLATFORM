package com.starplatform.security;

import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Applies transaction-local PostgreSQL session variables (`set_config(..., true)`)
 * so PostgreSQL Row-Level Security (RLS) enforces strict multi-school isolation
 * inside the current database transaction with zero connection-pool leakage.
 */
@Component
public class RlsSessionManager {

    @PersistenceContext
    private EntityManager entityManager;

    public void applyContext(UUID institutionId, UUID userId, boolean superAdmin) {
        entityManager
                .createNativeQuery(
                        "SELECT set_config('app.current_institution_id', :institutionId, true), " +
                        "set_config('app.current_user_id', :userId, true), " +
                        "set_config('app.is_super_admin', :superAdmin, true)"
                )
                .setParameter("institutionId", institutionId != null ? institutionId.toString() : "")
                .setParameter("userId", userId != null ? userId.toString() : "")
                .setParameter("superAdmin", Boolean.toString(superAdmin))
                .setFlushMode(FlushModeType.COMMIT)
                .getSingleResult();
    }

    public void applyCurrentTenantContext() {
        TenantContext.ContextData ctx = TenantContext.get();
        if (ctx == null) {
            applyContext(null, null, false);
        } else {
            applyContext(ctx.institutionId(), ctx.userId(), ctx.superAdmin());
        }
    }
}
