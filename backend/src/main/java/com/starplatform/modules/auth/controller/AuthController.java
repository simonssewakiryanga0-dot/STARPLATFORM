package com.starplatform.modules.auth.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.auth.dto.AuthResponse;
import com.starplatform.modules.auth.dto.AuthenticatedUserDto;
import com.starplatform.modules.auth.dto.ChangePasswordRequest;
import com.starplatform.modules.auth.dto.LoginRequest;
import com.starplatform.modules.auth.dto.RefreshTokenRequest;
import com.starplatform.modules.auth.dto.SessionDto;
import com.starplatform.modules.auth.service.AuthService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Centralized authentication & session endpoints matching STAR-API-001 Section 5.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Centralized login, token refresh, logout, and session management")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user", description = "Login via email or registration code (e.g., VU-SF-1024)")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = resolveClientIp(httpRequest);
        AuthResponse response = authService.login(request, ip);
        return ResponseEntity.ok(ApiResponse.ok("Login successful", response));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh access token", description = "Rotates refresh token and issues a new short-lived access token")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            @Valid @RequestBody RefreshTokenRequest request,
            HttpServletRequest httpRequest
    ) {
        String ip = resolveClientIp(httpRequest);
        AuthResponse response = authService.refresh(request, ip);
        return ResponseEntity.ok(ApiResponse.ok("Token refreshed successfully", response));
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout current session", description = "Revokes the active refresh session")
    public ResponseEntity<ApiResponse<Void>> logout(@AuthenticationPrincipal StarPrincipal principal) {
        authService.logout(principal);
        return ResponseEntity.ok(ApiResponse.ok("Logged out successfully"));
    }

    @GetMapping("/me")
    @Operation(summary = "Get current authenticated user", description = "Returns current user profile, roles, permissions, and school branding")
    public ResponseEntity<ApiResponse<AuthenticatedUserDto>> me(@AuthenticationPrincipal StarPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("Current user retrieved", authService.getCurrentUser(principal)));
    }

    @GetMapping("/sessions")
    @Operation(summary = "List active sessions", description = "Lists all active devices/sessions for the current user")
    public ResponseEntity<ApiResponse<List<SessionDto>>> listSessions(@AuthenticationPrincipal StarPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok("Active sessions retrieved", authService.listActiveSessions(principal)));
    }

    @DeleteMapping("/sessions/{id}")
    @Operation(summary = "Revoke a session", description = "Revokes a specific active session owned by the current user")
    public ResponseEntity<ApiResponse<Void>> revokeSession(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        authService.revokeSession(principal, id);
        return ResponseEntity.ok(ApiResponse.ok("Session revoked successfully"));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change password", description = "Updates user password and revokes other active sessions")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        authService.changePassword(principal, request);
        return ResponseEntity.ok(ApiResponse.ok("Password changed successfully"));
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded;
        }
        return request.getRemoteAddr();
    }
}
