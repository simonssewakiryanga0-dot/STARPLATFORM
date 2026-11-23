package com.starplatform.modules.subscriptions.controller;

import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.CreatePlanRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.CreateSubscriptionRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.EffectiveEntitlementsDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.PlanDto;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.RenewSubscriptionRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import com.starplatform.modules.subscriptions.service.SubscriptionService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Subscription plans, renewals, and backend entitlement checks (STAR-API-001 Section 9).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Subscription Management", description = "Subscription plans, institutional renewals, and feature entitlements")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    public SubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/subscription/plans")
    @Operation(summary = "List subscription plans")
    public ResponseEntity<ApiResponse<List<PlanDto>>> listPlans() {
        return ResponseEntity.ok(ApiResponse.ok("Subscription plans retrieved", subscriptionService.listPlans()));
    }

    @PostMapping("/subscription/plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Create subscription plan (Super Admin only)")
    public ResponseEntity<ApiResponse<PlanDto>> createPlan(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreatePlanRequest request
    ) {
        PlanDto created = subscriptionService.createPlan(request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Subscription plan created", created));
    }

    @PostMapping("/subscriptions")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Assign subscription to an institution (Super Admin only)")
    public ResponseEntity<ApiResponse<SubscriptionDto>> createSubscription(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateSubscriptionRequest request
    ) {
        SubscriptionDto created = subscriptionService.assignSubscription(request, principal.userId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Subscription assigned successfully", created));
    }

    @PostMapping("/subscriptions/{id}/renew")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Renew or upgrade an institutional subscription (Super Admin only)")
    public ResponseEntity<ApiResponse<SubscriptionDto>> renewSubscription(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody RenewSubscriptionRequest request
    ) {
        SubscriptionDto renewed = subscriptionService.renewSubscription(id, request, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok("Subscription renewed successfully", renewed));
    }

    @GetMapping("/institutions/{id}/subscription")
    @Operation(summary = "Get active subscription for an institution")
    public ResponseEntity<ApiResponse<SubscriptionDto>> getInstitutionSubscription(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        ensureSameTenantOrSuperAdmin(principal, id);
        SubscriptionDto dto = subscriptionService.getInstitutionSubscription(id)
                .orElseThrow(() -> new ResourceNotFoundException("SUBSCRIPTION_NOT_FOUND", "No subscription found"));
        return ResponseEntity.ok(ApiResponse.ok("Institution subscription retrieved", dto));
    }

    @GetMapping("/institutions/{id}/entitlements")
    @Operation(summary = "Get effective backend entitlements (with automatic FREE_TIER fallback on expiry)")
    public ResponseEntity<ApiResponse<EffectiveEntitlementsDto>> getInstitutionEntitlements(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        ensureSameTenantOrSuperAdmin(principal, id);
        return ResponseEntity.ok(ApiResponse.ok(
                "Institution entitlements retrieved",
                subscriptionService.getEffectiveEntitlements(id)
        ));
    }

    private void ensureSameTenantOrSuperAdmin(StarPrincipal principal, UUID institutionId) {
        if (!principal.superAdmin() && !institutionId.equals(principal.institutionId())) {
            throw new ForbiddenException("Cross-institution subscription access denied");
        }
    }
}
