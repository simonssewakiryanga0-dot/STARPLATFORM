package com.starplatform.security;

import jakarta.persistence.EntityManager;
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
        setLocal("app.current_institution_id", institutionId != null ? institutionId.toString() : "");
        setLocal("app.current_user_id", userId != null ? userId.toString() : "");
        setLocal("app.is_super_admin", Boolean.toString(superAdmin));
    }

    public void applyCurrentTenantContext() {
        TenantContext.ContextData ctx = TenantContext.get();
        if (ctx == null) {
            applyContext(null, null, false);
        } else {
            applyContext(ctx.institutionId(), ctx.userId(), ctx.superAdmin());
        }
    }

    private void setLocal(String key, String value) {
        entityManager
                .createNativeQuery("SELECT set_config(:key, :value, true)")
                .setParameter("key", key)
                .setParameter("value", value)
                .getSingleResult();
    }
}
