package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.entity.UserSession;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.auth.repository.UserSessionRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountCredentialsDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.PortalAccountStatusDto;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ProvisionPortalAccountRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.ResetPortalPasswordRequest;
import com.starplatform.modules.portal.dto.PortalAccountDtos.UpdatePortalAccountStatusRequest;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.repository.TeacherRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * RLS-aware transactional service allowing School Admins to provision, reset passwords for,
 * and suspend/reactivate Teacher and Student portal login accounts strictly within their own school.
 */
@Service
public class PortalAccountProvisioningService {

    private static final Set<String> ALLOWED_TEACHER_ROLES = Set.of("TEACHER", "LECTURER", "INSTRUCTOR");
    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghjkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "@#$%&*!";
    private static final String ALL_PASSWORD_CHARS = UPPER + LOWER + DIGITS + SYMBOLS;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final TeacherRepository teacherRepository;
    private final StudentRepository studentRepository;
    private final InstitutionRepository institutionRepository;
    private final UserRepository userRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final UserSessionRepository userSessionRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public PortalAccountProvisioningService(
            TeacherRepository teacherRepository,
            StudentRepository studentRepository,
            InstitutionRepository institutionRepository,
            UserRepository userRepository,
            InstitutionMembershipRepository membershipRepository,
            RoleRepository roleRepository,
            MembershipRoleRepository membershipRoleRepository,
            UserSessionRepository userSessionRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService
    ) {
        this.teacherRepository = teacherRepository;
        this.studentRepository = studentRepository;
        this.institutionRepository = institutionRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.userSessionRepository = userSessionRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    // ==================== TEACHER PORTAL ACCOUNTS ====================

    @Transactional(readOnly = true)
    public PortalAccountStatusDto getTeacherPortalAccount(UUID institutionId, UUID teacherId) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        return buildAccountStatus(institutionId, teacher.getUserId());
    }

    @Transactional
    public PortalAccountCredentialsDto provisionTeacherPortalAccount(
            UUID institutionId,
            UUID teacherId,
            ProvisionPortalAccountRequest req,
            UUID actorUserId
    ) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        if (teacher.getUserId() != null) {
            throw new ConflictException(
                    "PORTAL_ACCOUNT_ALREADY_EXISTS",
                    "This teacher already has a linked portal login account. Use Reset Password if they need new credentials."
            );
        }

        String requestedRole = (req != null && StringUtils.hasText(req.roleName()))
                ? req.roleName().trim().toUpperCase(Locale.ROOT)
                : "TEACHER";
        if (!ALLOWED_TEACHER_ROLES.contains(requestedRole)) {
            throw new BusinessValidationException(
                    "INVALID_PORTAL_ROLE",
                    "Teacher portal accounts can only be assigned TEACHER, LECTURER, or INSTRUCTOR roles."
            );
        }

        String username = resolveUsername(req != null ? req.username() : null, teacher.getStaffNumber());
        String email = resolveEmail(req != null ? req.email() : null, teacher.getEmail());
        PasswordChoice password = resolveAndValidatePassword(req != null ? req.temporaryPassword() : null);

        ProvisionedResult result = createLinkedUserAccount(
                institutionId,
                teacher.getFirstName(),
                teacher.getLastName(),
                username,
                email,
                teacher.getPhoneNumber(),
                password.plaintext(),
                requestedRole,
                actorUserId
        );

        teacher.setUserId(result.user().getId());
        if (!StringUtils.hasText(teacher.getEmail())) {
            teacher.setEmail(email);
        }
        teacherRepository.save(teacher);

        auditService.record(
                institutionId, actorUserId, "TEACHER_PORTAL_PROVISIONED", "Teacher", teacher.getId(),
                AuditLog.AuditLevel.SUCCESS, "Provisioned portal login " + username + " (" + requestedRole + ")",
                null, Map.of("username", username, "email", email, "role", requestedRole, "userId", result.user().getId())
        );

        return new PortalAccountCredentialsDto(
                result.user().getId(),
                result.user().getUsername(),
                result.user().getEmail(),
                requestedRole,
                result.user().getAccountStatus().name(),
                password.plaintext(),
                password.generated()
        );
    }

    @Transactional
    public PortalAccountCredentialsDto resetTeacherPortalPassword(
            UUID institutionId,
            UUID teacherId,
            ResetPortalPasswordRequest req,
            UUID actorUserId
    ) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        if (teacher.getUserId() == null) {
            throw new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "No portal login account is provisioned for this teacher yet.");
        }
        return resetLinkedUserPassword(
                institutionId, teacher.getUserId(), "Teacher", teacher.getId(),
                "TEACHER_PORTAL_PASSWORD_RESET", req, actorUserId
        );
    }

    @Transactional
    public PortalAccountStatusDto updateTeacherPortalAccountStatus(
            UUID institutionId,
            UUID teacherId,
            UpdatePortalAccountStatusRequest req,
            UUID actorUserId
    ) {
        Teacher teacher = findTeacherOrThrow(institutionId, teacherId);
        if (teacher.getUserId() == null) {
            throw new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "No portal login account is provisioned for this teacher yet.");
        }
        return updateLinkedUserStatus(
                institutionId, teacher.getUserId(), "Teacher", teacher.getId(),
                "TEACHER_PORTAL_STATUS_UPDATED", req, actorUserId
        );
    }

    // ==================== STUDENT PORTAL ACCOUNTS ====================

    @Transactional(readOnly = true)
    public PortalAccountStatusDto getStudentPortalAccount(UUID institutionId, UUID studentId) {
        Student student = findStudentOrThrow(institutionId, studentId);
        return buildAccountStatus(institutionId, student.getUserId());
    }

    @Transactional
    public PortalAccountCredentialsDto provisionStudentPortalAccount(
            UUID institutionId,
            UUID studentId,
            ProvisionPortalAccountRequest req,
            UUID actorUserId
    ) {
        Student student = findStudentOrThrow(institutionId, studentId);
        if (student.getUserId() != null) {
            throw new ConflictException(
                    "PORTAL_ACCOUNT_ALREADY_EXISTS",
                    "This student already has a linked portal login account. Use Reset Password if they need new credentials."
            );
        }

        if (req != null && StringUtils.hasText(req.roleName()) && !"STUDENT".equalsIgnoreCase(req.roleName().trim())) {
            throw new BusinessValidationException(
                    "INVALID_PORTAL_ROLE",
                    "Student portal accounts can only be assigned the STUDENT role."
            );
        }

        String username = resolveUsername(req != null ? req.username() : null, student.getAdmissionNumber());
        String email = resolveEmail(req != null ? req.email() : null, student.getEmail());
        PasswordChoice password = resolveAndValidatePassword(req != null ? req.temporaryPassword() : null);

        ProvisionedResult result = createLinkedUserAccount(
                institutionId,
                student.getFirstName(),
                student.getLastName(),
                username,
                email,
                student.getPhoneNumber(),
                password.plaintext(),
                "STUDENT",
                actorUserId
        );

        student.setUserId(result.user().getId());
        if (!StringUtils.hasText(student.getEmail())) {
            student.setEmail(email);
        }
        studentRepository.save(student);

        auditService.record(
                institutionId, actorUserId, "STUDENT_PORTAL_PROVISIONED", "Student", student.getId(),
                AuditLog.AuditLevel.SUCCESS, "Provisioned student portal login " + username,
                null, Map.of("username", username, "email", email, "role", "STUDENT", "userId", result.user().getId())
        );

        return new PortalAccountCredentialsDto(
                result.user().getId(),
                result.user().getUsername(),
                result.user().getEmail(),
                "STUDENT",
                result.user().getAccountStatus().name(),
                password.plaintext(),
                password.generated()
        );
    }

    @Transactional
    public PortalAccountCredentialsDto resetStudentPortalPassword(
            UUID institutionId,
            UUID studentId,
            ResetPortalPasswordRequest req,
            UUID actorUserId
    ) {
        Student student = findStudentOrThrow(institutionId, studentId);
        if (student.getUserId() == null) {
            throw new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "No portal login account is provisioned for this student yet.");
        }
        return resetLinkedUserPassword(
                institutionId, student.getUserId(), "Student", student.getId(),
                "STUDENT_PORTAL_PASSWORD_RESET", req, actorUserId
        );
    }

    @Transactional
    public PortalAccountStatusDto updateStudentPortalAccountStatus(
            UUID institutionId,
            UUID studentId,
            UpdatePortalAccountStatusRequest req,
            UUID actorUserId
    ) {
        Student student = findStudentOrThrow(institutionId, studentId);
        if (student.getUserId() == null) {
            throw new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "No portal login account is provisioned for this student yet.");
        }
        return updateLinkedUserStatus(
                institutionId, student.getUserId(), "Student", student.getId(),
                "STUDENT_PORTAL_STATUS_UPDATED", req, actorUserId
        );
    }

    // ==================== INTERNAL HELPERS ====================

    private ProvisionedResult createLinkedUserAccount(
            UUID institutionId,
            String firstName,
            String lastName,
            String username,
            String email,
            String phoneNumber,
            String plaintextPassword,
            String roleName,
            UUID actorUserId
    ) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("EMAIL_ALREADY_EXISTS", "A user account with email '" + email + "' already exists.");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new ConflictException("USERNAME_ALREADY_EXISTS", "A user account with username '" + username + "' already exists.");
        }

        Institution institution = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "School not found"));
        Role role = roleRepository.findByRoleName(roleName)
                .orElseThrow(() -> new ResourceNotFoundException("ROLE_NOT_FOUND", "System role not configured: " + roleName));

        User user = new User();
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setUsername(username);
        user.setEmail(email);
        user.setPhoneNumber(phoneNumber);
        user.setPasswordHash(passwordEncoder.encode(plaintextPassword));
        user.setAccountStatus(User.AccountStatus.ACTIVE);
        user.setEmailVerified(true);
        User savedUser = userRepository.save(user);

        InstitutionMembership membership = new InstitutionMembership();
        membership.setInstitution(institution);
        membership.setUser(savedUser);
        membership.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);
        InstitutionMembership savedMembership = membershipRepository.save(membership);

        MembershipRole membershipRole = new MembershipRole();
        membershipRole.setMembership(savedMembership);
        membershipRole.setRole(role);
        membershipRole.setAssignedBy(actorUserId);
        membershipRoleRepository.save(membershipRole);

        return new ProvisionedResult(savedUser, savedMembership, roleName);
    }

    private PortalAccountCredentialsDto resetLinkedUserPassword(
            UUID institutionId,
            UUID userId,
            String entityType,
            UUID entityId,
            String auditAction,
            ResetPortalPasswordRequest req,
            UUID actorUserId
    ) {
        InstitutionMembership membership = membershipRepository
                .findByUserIdAndInstitutionIdWithInstitution(userId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "Portal membership not found in this school"));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Linked user account not found"));

        PasswordChoice password = resolveAndValidatePassword(req != null ? req.temporaryPassword() : null);
        user.setPasswordHash(passwordEncoder.encode(password.plaintext()));
        userRepository.save(user);

        int revokedSessions = revokeAllActiveSessions(userId);
        String roleName = resolvePrimaryRoleName(membership.getId());

        auditService.record(
                institutionId, actorUserId, auditAction, entityType, entityId,
                AuditLog.AuditLevel.WARNING, "Reset portal password for " + user.getUsername() + " (revoked " + revokedSessions + " session(s))",
                null, Map.of("username", user.getUsername(), "revokedSessions", revokedSessions)
        );

        return new PortalAccountCredentialsDto(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                roleName,
                user.getAccountStatus().name(),
                password.plaintext(),
                password.generated()
        );
    }

    private PortalAccountStatusDto updateLinkedUserStatus(
            UUID institutionId,
            UUID userId,
            String entityType,
            UUID entityId,
            String auditAction,
            UpdatePortalAccountStatusRequest req,
            UUID actorUserId
    ) {
        String normalized = req != null && StringUtils.hasText(req.status())
                ? req.status().trim().toUpperCase(Locale.ROOT)
                : "";
        boolean activate;
        if ("ACTIVE".equals(normalized)) {
            activate = true;
        } else if ("SUSPENDED".equals(normalized)) {
            activate = false;
        } else {
            throw new BusinessValidationException("INVALID_PORTAL_STATUS", "Status must be ACTIVE or SUSPENDED.");
        }

        InstitutionMembership membership = membershipRepository
                .findByUserIdAndInstitutionIdWithInstitution(userId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PORTAL_ACCOUNT_NOT_FOUND", "Portal membership not found in this school"));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Linked user account not found"));

        membership.setMembershipStatus(activate
                ? InstitutionMembership.MembershipStatus.ACTIVE
                : InstitutionMembership.MembershipStatus.SUSPENDED);
        membershipRepository.save(membership);

        user.setAccountStatus(activate ? User.AccountStatus.ACTIVE : User.AccountStatus.SUSPENDED);
        userRepository.save(user);

        int revokedSessions = activate ? 0 : revokeAllActiveSessions(userId);
        String roleName = resolvePrimaryRoleName(membership.getId());

        auditService.record(
                institutionId, actorUserId, auditAction, entityType, entityId,
                activate ? AuditLog.AuditLevel.SUCCESS : AuditLog.AuditLevel.WARNING,
                (activate ? "Activated" : "Suspended") + " portal access for " + user.getUsername(),
                null, Map.of("username", user.getUsername(), "status", normalized, "revokedSessions", revokedSessions)
        );

        return new PortalAccountStatusDto(
                true,
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getAccountStatus().name(),
                membership.getMembershipStatus().name(),
                roleName,
                user.getLastLoginAt()
        );
    }

    private PortalAccountStatusDto buildAccountStatus(UUID institutionId, UUID userId) {
        if (userId == null) {
            return PortalAccountStatusDto.unlinked();
        }
        InstitutionMembership membership = membershipRepository
                .findByUserIdAndInstitutionIdWithInstitution(userId, institutionId)
                .orElse(null);
        User user = userRepository.findById(userId).orElse(null);
        if (membership == null || user == null) {
            return PortalAccountStatusDto.unlinked();
        }
        return new PortalAccountStatusDto(
                true,
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getAccountStatus().name(),
                membership.getMembershipStatus().name(),
                resolvePrimaryRoleName(membership.getId()),
                user.getLastLoginAt()
        );
    }

    private String resolvePrimaryRoleName(UUID membershipId) {
        List<MembershipRole> roles = membershipRoleRepository.findAllWithRoleAndPermissionsByMembershipId(membershipId);
        return roles.isEmpty() ? null : roles.get(0).getRole().getRoleName();
    }

    private int revokeAllActiveSessions(UUID userId) {
        List<UserSession> activeSessions = userSessionRepository.findAllByUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(userId);
        Instant now = Instant.now();
        for (UserSession session : activeSessions) {
            session.setRevokedAt(now);
            userSessionRepository.save(session);
        }
        return activeSessions.size();
    }

    private Teacher findTeacherOrThrow(UUID institutionId, UUID teacherId) {
        return teacherRepository.findByIdAndInstitutionId(teacherId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("TEACHER_NOT_FOUND", "Teacher not found in this school"));
    }

    private Student findStudentOrThrow(UUID institutionId, UUID studentId) {
        return studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found in this school"));
    }

    private static String resolveUsername(String requested, String fallbackCode) {
        String candidate = StringUtils.hasText(requested) ? requested.trim() : fallbackCode;
        if (!StringUtils.hasText(candidate)) {
            throw new BusinessValidationException("USERNAME_REQUIRED", "A username or staff/admission number is required.");
        }
        String cleaned = candidate.trim();
        if (cleaned.length() < 3 || cleaned.length() > 100) {
            throw new BusinessValidationException("INVALID_USERNAME", "Username must be between 3 and 100 characters.");
        }
        return cleaned;
    }

    private static String resolveEmail(String requested, String fallbackEmail) {
        String candidate = StringUtils.hasText(requested) ? requested.trim() : fallbackEmail;
        if (!StringUtils.hasText(candidate) || !candidate.contains("@")) {
            throw new BusinessValidationException(
                    "EMAIL_REQUIRED",
                    "A valid login email address is required to provision a portal account."
            );
        }
        return candidate.trim().toLowerCase(Locale.ROOT);
    }

    private static PasswordChoice resolveAndValidatePassword(String requested) {
        if (!StringUtils.hasText(requested)) {
            return new PasswordChoice(generateStrongTemporaryPassword(), true);
        }
        String trimmed = requested.trim();
        if (trimmed.length() < 8
                || !trimmed.chars().anyMatch(Character::isUpperCase)
                || !trimmed.chars().anyMatch(Character::isLowerCase)
                || !trimmed.chars().anyMatch(Character::isDigit)) {
            throw new BusinessValidationException(
                    "WEAK_PASSWORD",
                    "Password must be at least 8 characters and include uppercase, lowercase, and a number."
            );
        }
        return new PasswordChoice(trimmed, false);
    }

    static String generateStrongTemporaryPassword() {
        char[] chars = new char[12];
        chars[0] = UPPER.charAt(SECURE_RANDOM.nextInt(UPPER.length()));
        chars[1] = LOWER.charAt(SECURE_RANDOM.nextInt(LOWER.length()));
        chars[2] = DIGITS.charAt(SECURE_RANDOM.nextInt(DIGITS.length()));
        chars[3] = SYMBOLS.charAt(SECURE_RANDOM.nextInt(SYMBOLS.length()));
        for (int i = 4; i < chars.length; i++) {
            chars[i] = ALL_PASSWORD_CHARS.charAt(SECURE_RANDOM.nextInt(ALL_PASSWORD_CHARS.length()));
        }
        for (int i = chars.length - 1; i > 0; i--) {
            int j = SECURE_RANDOM.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }

    private record PasswordChoice(String plaintext, boolean generated) {
    }

    private record ProvisionedResult(User user, InstitutionMembership membership, String roleName) {
    }
}
