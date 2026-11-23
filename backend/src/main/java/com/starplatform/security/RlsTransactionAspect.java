package com.starplatform.security;

import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Automatically applies the verified TenantContext to PostgreSQL Row-Level Security
 * whenever a @Transactional service method executes inside an active DB transaction.
 */
@Aspect
@Component
@Order(10)
public class RlsTransactionAspect {

    private final RlsSessionManager rlsSessionManager;

    public RlsTransactionAspect(RlsSessionManager rlsSessionManager) {
        this.rlsSessionManager = rlsSessionManager;
    }

    @Before("within(com.starplatform.modules..*) && (@within(org.springframework.transaction.annotation.Transactional) || @annotation(org.springframework.transaction.annotation.Transactional))")
    public void applyRlsContextBeforeTransactionalMethod() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            rlsSessionManager.applyCurrentTenantContext();
        }
    }
}
