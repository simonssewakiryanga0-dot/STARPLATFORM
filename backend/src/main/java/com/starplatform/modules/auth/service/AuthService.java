package com.starplatform.modules.auth.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ForbiddenException;
import com.starplatform.common.exception.MultiInstitutionSelectionException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.modules.auth.dto.AuthResponse;
import com.starplatform.modules.auth.dto.AuthenticatedUserDto;
import com.starplatform.modules.auth.dto.ChangePasswordRequest;
import com.starplatform.modules.auth.dto.InstitutionSummaryDto;
import com.starplatform.modules.auth.dto.LoginRequest;
import com.starplatform.modules.auth.dto.RefreshTokenRequest;
import com.starplatform.modules.auth.dto.SessionDto;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Permission;
import com.starplatform.modules.auth.entity.PlatformUserRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.entity.UserSession;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.PlatformUserRoleRepository;
import com.starplatform.modules.auth.repository.UserSessionRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.JwtService;
import com.starplatform.security.RlsSessionManager;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TokenHashUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Core authentication, session rotation, and multi-tenant login context resolution service.
 * Enforces BCrypt password checks, active account/institution status, and strict tenant membership.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserSessionRepository userSessionRepository;
    private final InstitutionRepository institutionRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final PlatformUserRoleRepository platformUserRoleRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RlsSessionManager rlsSessionManager;

    public AuthService(
            UserRepository userRepository,
            UserSessionRepository userSessionRepository,
            InstitutionRepository institutionRepository,
            InstitutionMembershipRepository membershipRepository,
            PlatformUserRoleRepository platformUserRoleRepository,
            MembershipRoleRepository membershipRoleRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RlsSessionManager rlsSessionManager
    ) {
        this.userRepository = userRepository;
        this.userSessionRepository = userSessionRepository;
        this.institutionRepository = institutionRepository;
        this.membershipRepository = membershipRepository;
        this.platformUserRoleRepository = platformUserRoleRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.rlsSessionManager = rlsSessionManager;
    }

    @Transactional
    public AuthResponse login(LoginRequest request, String clientIp) {
        String identifier = request.resolvedIdentifier();
        if (!StringUtils.hasText(identifier)) {
            throw new BusinessValidationException("IDENTIFIER_REQUIRED", "Email or registration number is required");
        }

        User user = userRepository.findByIdentifier(identifier)
                .orElseThrow(() -> new UnauthorizedException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid credentials");
        }

        if (user.getAccountStatus() != User.AccountStatus.ACTIVE) {
            throw new ForbiddenException("Account is not active. Please contact your administrator.");
        }

        // Bind current user context in PostgreSQL RLS so user's own memberships can be queried safely
        rlsSessionManager.applyContext(null, user.getId(), false);

        ResolvedAccess access = resolveUserAccess(user, identifier, request.institutionCode());

        // Create revocable hashed refresh session
        String rawRefreshToken = TokenHashUtil.generateOpaqueToken();
        UserSession session = new UserSession();
        session.setUser(user);
        session.setSessionTokenHash(TokenHashUtil.sha256Hex(rawRefreshToken));
        session.setClientType(request.clientType() != null ? request.clientType() : UserSession.ClientType.WEB);
        session.setDeviceName(request.deviceName());
        session.setIpAddress(sanitizeIp(clientIp));
        session.setExpiresAt(Instant.now().plusSeconds(jwtService.getRefreshExpirationSeconds()));
        userSessionRepository.save(session);

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        StarPrincipal principal = new StarPrincipal(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                access.institution() != null ? access.institution().getId() : null,
                access.superAdmin(),
                access.roles(),
                access.permissions(),
                session.getId()
        );

        String accessToken = jwtService.generateAccessToken(principal);
        return new AuthResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                toUserDto(user, access)
        );
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request, String clientIp) {
        String tokenHash = TokenHashUtil.sha256Hex(request.refreshToken().trim());
        UserSession session = userSessionRepository.findBySessionTokenHashWithUser(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid or expired refresh token"));

        Instant now = Instant.now();
        if (!session.isActive(now)) {
            throw new UnauthorizedException("Session has expired or been revoked");
        }

        User user = session.getUser();
        if (user.getAccountStatus() != User.AccountStatus.ACTIVE) {
            throw new ForbiddenException("Account is no longer active");
        }

        rlsSessionManager.applyContext(null, user.getId(), false);
        ResolvedAccess access = resolveUserAccess(user, user.getEmail(), null);

        // Rotate refresh token on every refresh call
        String newRawRefreshToken = TokenHashUtil.generateOpaqueToken();
        session.setSessionTokenHash(TokenHashUtil.sha256Hex(newRawRefreshToken));
        session.setExpiresAt(now.plusSeconds(jwtService.getRefreshExpirationSeconds()));
        if (StringUtils.hasText(clientIp)) {
            session.setIpAddress(sanitizeIp(clientIp));
        }
        userSessionRepository.save(session);

        StarPrincipal principal = new StarPrincipal(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                access.institution() != null ? access.institution().getId() : null,
                access.superAdmin(),
                access.roles(),
                access.permissions(),
                session.getId()
        );

        String newAccessToken = jwtService.generateAccessToken(principal);
        return new AuthResponse(
                newAccessToken,
                newRawRefreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                toUserDto(user, access)
        );
    }

    @Transactional
    public void logout(StarPrincipal principal) {
        if (principal.sessionId() == null) {
            return;
        }
        userSessionRepository.findByIdAndUserId(principal.sessionId(), principal.userId())
                .ifPresent(session -> {
                    session.setRevokedAt(Instant.now());
                    userSessionRepository.save(session);
                });
    }

    @Transactional(readOnly = true)
    public AuthenticatedUserDto getCurrentUser(StarPrincipal principal) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new UnauthorizedException("User account not found"));

        Institution institution = null;
        if (principal.institutionId() != null) {
            institution = institutionRepository.findById(principal.institutionId()).orElse(null);
        }

        return new AuthenticatedUserDto(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getProfileImageKey(),
                principal.superAdmin(),
                principal.roles(),
                principal.permissions(),
                principal.institutionId(),
                institution != null ? InstitutionSummaryDto.from(institution) : null
        );
    }

    @Transactional(readOnly = true)
    public List<SessionDto> listActiveSessions(StarPrincipal principal) {
        Instant now = Instant.now();
        return userSessionRepository.findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(principal.userId())
                .stream()
                .filter(s -> s.isActive(now))
                .map(s -> SessionDto.from(s, principal.sessionId()))
                .toList();
    }

    @Transactional
    public void revokeSession(StarPrincipal principal, UUID sessionId) {
        UserSession session = userSessionRepository.findByIdAndUserId(sessionId, principal.userId())
                .orElseThrow(() -> new ResourceNotFoundException("SESSION_NOT_FOUND", "Session not found"));
        session.setRevokedAt(Instant.now());
        userSessionRepository.save(session);
    }

    @Transactional
    public void changePassword(StarPrincipal principal, ChangePasswordRequest request) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> new UnauthorizedException("User account not found"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessValidationException("INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);

        // Revoke all other active sessions so compromised devices lose access immediately
        Instant now = Instant.now();
        List<UserSession> activeSessions =
                userSessionRepository.findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(user.getId());
        for (UserSession session : activeSessions) {
            if (!session.getId().equals(principal.sessionId())) {
                session.setRevokedAt(now);
            }
        }
        userSessionRepository.saveAll(activeSessions);
    }

    private ResolvedAccess resolveUserAccess(User user, String identifier, String requestedInstitutionCode) {
        // 1. Check platform-level roles (e.g., SUPER_ADMIN, SUPPORT_OFFICER)
        List<PlatformUserRole> platformRoles = platformUserRoleRepository.findAllWithRoleAndPermissionsByUserId(user.getId());
        boolean isSuperAdmin = platformRoles.stream()
                .anyMatch(pr -> "SUPER_ADMIN".equals(pr.getRole().getRoleName()));

        if (!platformRoles.isEmpty() && !StringUtils.hasText(requestedInstitutionCode)) {
            return buildAccess(platformRoles.stream().map(PlatformUserRole::getRole).toList(), null, isSuperAdmin);
        }

        // 2. Institutional membership resolution (with automatic school-code detection from prefix like VU-SF-1024)
        List<InstitutionMembership> activeMemberships = membershipRepository
                .findByUserIdAndStatusWithInstitution(user.getId(), InstitutionMembership.MembershipStatus.ACTIVE);

        if (activeMemberships.isEmpty()) {
            if (!platformRoles.isEmpty()) {
                return buildAccess(platformRoles.stream().map(PlatformUserRole::getRole).toList(), null, isSuperAdmin);
            }
            throw new ForbiddenException("No active institution membership found for this account");
        }

        String candidateCode = StringUtils.hasText(requestedInstitutionCode)
                ? requestedInstitutionCode.trim()
                : extractPrefixSchoolCode(identifier).orElse(null);

        InstitutionMembership selectedMembership;
        if (StringUtils.hasText(candidateCode)) {
            selectedMembership = activeMemberships.stream()
                    .filter(m -> m.getInstitution().getInstitutionCode().equalsIgnoreCase(candidateCode))
                    .findFirst()
                    .orElseGet(() -> {
                        if (activeMemberships.size() == 1 && !StringUtils.hasText(requestedInstitutionCode)) {
                            return activeMemberships.get(0);
                        }
                        throw new ForbiddenException("Account is not authorized for institution code: " + candidateCode);
                    });
        } else if (activeMemberships.size() == 1) {
            selectedMembership = activeMemberships.get(0);
        } else {
            List<MultiInstitutionSelectionException.InstitutionOption> options = activeMemberships.stream()
                    .map(InstitutionMembership::getInstitution)
                    .filter(inst -> inst.getStatus() == Institution.InstitutionStatus.ACTIVE)
                    .map(inst -> new MultiInstitutionSelectionException.InstitutionOption(
                            inst.getInstitutionCode(),
                            inst.getInstitutionName(),
                            inst.getInstitutionType() != null ? inst.getInstitutionType().name() : null
                    ))
                    .toList();
            if (options.size() == 1) {
                selectedMembership = activeMemberships.stream()
                        .filter(m -> m.getInstitution().getInstitutionCode().equalsIgnoreCase(options.get(0).code()))
                        .findFirst()
                        .orElse(activeMemberships.get(0));
            } else {
                throw new MultiInstitutionSelectionException(options);
            }
        }

        Institution institution = selectedMembership.getInstitution();
        if (institution.getStatus() != Institution.InstitutionStatus.ACTIVE) {
            throw new ForbiddenException("This institution account is currently " + institution.getStatus().name().toLowerCase());
        }

        // Apply verified tenant context before reading membership roles under RLS
        rlsSessionManager.applyContext(institution.getId(), user.getId(), false);

        List<Role> memberRoles = membershipRoleRepository
                .findAllWithRoleAndPermissionsByMembershipId(selectedMembership.getId())
                .stream()
                .map(MembershipRole::getRole)
                .toList();

        if (memberRoles.isEmpty()) {
            throw new ForbiddenException("No roles are assigned to your institution membership");
        }

        return buildAccess(memberRoles, institution, false);
    }

    private ResolvedAccess buildAccess(List<Role> roles, Institution institution, boolean superAdmin) {
        Set<String> roleNames = new LinkedHashSet<>();
        Set<String> permissionCodes = new LinkedHashSet<>();
        for (Role role : roles) {
            roleNames.add(role.getRoleName());
            for (Permission permission : role.getPermissions()) {
                permissionCodes.add(permission.getPermissionCode());
            }
        }
        return new ResolvedAccess(
                List.copyOf(roleNames),
                List.copyOf(permissionCodes),
                institution,
                superAdmin
        );
    }

    /**
     * Supports the Login Screen mockup UX ("VU-SF-1024 — Your code tells us your school")
     * by extracting the leading institution prefix before the first hyphen.
     */
    private Optional<String> extractPrefixSchoolCode(String identifier) {
        if (!StringUtils.hasText(identifier) || identifier.contains("@")) {
            return Optional.empty();
        }
        int dashIdx = identifier.indexOf('-');
        if (dashIdx >= 2 && dashIdx <= 12) {
            return Optional.of(identifier.substring(0, dashIdx).trim());
        }
        return Optional.empty();
    }

    private AuthenticatedUserDto toUserDto(User user, ResolvedAccess access) {
        return new AuthenticatedUserDto(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getProfileImageKey(),
                access.superAdmin(),
                access.roles(),
                access.permissions(),
                access.institution() != null ? access.institution().getId() : null,
                access.institution() != null ? InstitutionSummaryDto.from(access.institution()) : null
        );
    }

    private String sanitizeIp(String rawIp) {
        if (!StringUtils.hasText(rawIp)) {
            return null;
        }
        String first = rawIp.split(",")[0].trim();
        return first.length() <= 45 ? first : null;
    }

    private record ResolvedAccess(
            List<String> roles,
            List<String> permissions,
            Institution institution,
            boolean superAdmin
    ) {
    }
}
