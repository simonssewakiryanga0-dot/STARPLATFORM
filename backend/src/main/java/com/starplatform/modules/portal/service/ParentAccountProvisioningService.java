package com.starplatform.modules.portal.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.portal.entity.ParentStudentLink;
import com.starplatform.modules.portal.repository.ParentStudentLinkRepository;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * School Admin service for provisioning PARENT portal login accounts and linking/unlinking
 * parents to students strictly inside the admin's own institution.
 */
@Service
public class ParentAccountProvisioningService {

    private static final String UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghjkmnpqrstuvwxyz";
    private static final String DIGITS = "23456789";
    private static final String SYMBOLS = "@#$%&*!";
    private static final String ALL = UPPER + LOWER + DIGITS + SYMBOLS;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StudentRepository studentRepository;
    private final InstitutionRepository institutionRepository;
    private final UserRepository userRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final RoleRepository roleRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final ParentStudentLinkRepository linkRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public ParentAccountProvisioningService(
            StudentRepository studentRepository,
            InstitutionRepository institutionRepository,
            UserRepository userRepository,
            InstitutionMembershipRepository membershipRepository,
            RoleRepository roleRepository,
            MembershipRoleRepository membershipRoleRepository,
            ParentStudentLinkRepository linkRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService
    ) {
        this.studentRepository = studentRepository;
        this.institutionRepository = institutionRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.roleRepository = roleRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.linkRepository = linkRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public record LinkParentRequest(
            @NotBlank(message = "Parent full name is required") @Size(max = 180) String fullName,
            @NotBlank(message = "Parent email is required") @Email @Size(max = 255) String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 40) String relationship,
            boolean primaryGuardian,
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters") String temporaryPassword
    ) {
    }

    public record LinkedParentDto(
            UUID linkId,
            UUID parentUserId,
            String fullName,
            String email,
            String phoneNumber,
            String relationship,
            boolean primaryGuardian,
            String accountStatus,
            Instant linkedAt,
            boolean newlyProvisionedAccount,
            String temporaryPassword
    ) {
    }

    @Transactional(readOnly = true)
    public List<LinkedParentDto> listLinkedParents(UUID institutionId, UUID studentId) {
        findStudentOrThrow(institutionId, studentId);
        List<ParentStudentLink> links = linkRepository
                .findAllByInstitutionIdAndStudentIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
                        institutionId, studentId, ParentStudentLink.Status.ACTIVE);
        return links.stream().map(link -> {
            User u = userRepository.findById(link.getParentUserId()).orElse(null);
            String name = u != null ? (u.getFirstName() + " " + u.getLastName()).trim() : "Parent";
            return new LinkedParentDto(
                    link.getId(),
                    link.getParentUserId(),
                    name,
                    u != null ? u.getEmail() : "-",
                    u != null ? u.getPhoneNumber() : null,
                    link.getRelationship(),
                    link.isPrimaryGuardian(),
                    u != null ? u.getAccountStatus().name() : "UNKNOWN",
                    link.getCreatedAt(),
                    false,
                    null
            );
        }).toList();
    }

    @Transactional
    public LinkedParentDto provisionOrLinkParent(
            UUID institutionId,
            UUID studentId,
            LinkParentRequest req,
            UUID actorUserId
    ) {
        Student student = findStudentOrThrow(institutionId, studentId);
        Institution institution = institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
        Role parentRole = roleRepository.findByRoleName("PARENT")
                .orElseThrow(() -> new IllegalStateException("PARENT seed role missing (ensure V17 migration applied)"));

        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        String relationship = StringUtils.hasText(req.relationship())
                ? req.relationship().trim().toUpperCase(Locale.ROOT)
                : "GUARDIAN";

        User parentUser = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        boolean newlyCreated = false;
        String plaintextPassword = null;

        if (parentUser == null) {
            plaintextPassword = StringUtils.hasText(req.temporaryPassword())
                    ? req.temporaryPassword().trim()
                    : generateTempPassword();
            if (plaintextPassword.length() < 8) {
                throw new BusinessValidationException("WEAK_PASSWORD", "Parent password must be at least 8 characters");
            }
            String[] nameParts = req.fullName().trim().split("\\s+", 2);
            User created = new User();
            created.setFirstName(nameParts[0]);
            created.setLastName(nameParts.length > 1 ? nameParts[1] : "");
            created.setEmail(normalizedEmail);
            created.setUsername(buildUniqueUsername(institution.getInstitutionCode(), normalizedEmail));
            created.setPhoneNumber(StringUtils.hasText(req.phoneNumber()) ? req.phoneNumber().trim() : null);
            created.setPasswordHash(passwordEncoder.encode(plaintextPassword));
            created.setAccountStatus(User.AccountStatus.ACTIVE);
            created.setEmailVerified(true);
            parentUser = userRepository.save(created);
            newlyCreated = true;
        }

        // Ensure active institution membership + PARENT role inside this institution
        User finalParentUser = parentUser;
        InstitutionMembership membership = membershipRepository
                .findByUserIdAndInstitutionIdWithInstitution(finalParentUser.getId(), institutionId)
                .orElseGet(() -> {
                    InstitutionMembership m = new InstitutionMembership();
                    m.setInstitution(institution);
                    m.setUser(finalParentUser);
                    m.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);
                    return membershipRepository.save(m);
                });

        boolean hasParentRole = membershipRoleRepository.findAllWithRoleAndPermissionsByMembershipId(membership.getId()).stream()
                .anyMatch(mr -> mr.getRole() != null && "PARENT".equalsIgnoreCase(mr.getRole().getRoleName()));
        if (!hasParentRole) {
            MembershipRole mr = new MembershipRole();
            mr.setMembership(membership);
            mr.setRole(parentRole);
            mr.setAssignedBy(actorUserId);
            membershipRoleRepository.save(mr);
        }

        // Create or reactivate parent-student link inside this institution
        ParentStudentLink existingLink = linkRepository
                .findByInstitutionIdAndParentUserIdAndStudentId(institutionId, parentUser.getId(), student.getId())
                .orElse(null);

        ParentStudentLink savedLink;
        if (existingLink != null) {
            if (existingLink.getStatus() == ParentStudentLink.Status.ACTIVE) {
                throw new ConflictException("PARENT_ALREADY_LINKED", "This parent account is already linked to the student");
            }
            existingLink.setStatus(ParentStudentLink.Status.ACTIVE);
            existingLink.setRelationship(relationship);
            existingLink.setPrimaryGuardian(req.primaryGuardian());
            savedLink = linkRepository.save(existingLink);
        } else {
            ParentStudentLink link = new ParentStudentLink();
            link.setInstitutionId(institutionId);
            link.setParentUserId(parentUser.getId());
            link.setStudentId(student.getId());
            link.setRelationship(relationship);
            link.setPrimaryGuardian(req.primaryGuardian());
            link.setStatus(ParentStudentLink.Status.ACTIVE);
            savedLink = linkRepository.save(link);
        }

        if (auditService != null) {
            auditService.record(
                    institutionId, actorUserId, "PARENT_STUDENT_LINKED", "ParentStudentLink",
                    savedLink.getId(), AuditLog.AuditLevel.SUCCESS,
                    "Linked parent " + normalizedEmail + " to student " + student.getAdmissionNumber(),
                    null, Map.of("studentId", student.getId().toString(), "parentUserId", parentUser.getId().toString())
            );
        }

        return new LinkedParentDto(
                savedLink.getId(),
                parentUser.getId(),
                (parentUser.getFirstName() + " " + parentUser.getLastName()).trim(),
                parentUser.getEmail(),
                parentUser.getPhoneNumber(),
                savedLink.getRelationship(),
                savedLink.isPrimaryGuardian(),
                parentUser.getAccountStatus().name(),
                savedLink.getCreatedAt(),
                newlyCreated,
                plaintextPassword
        );
    }

    @Transactional
    public void unlinkParent(UUID institutionId, UUID studentId, UUID linkId, UUID actorUserId) {
        findStudentOrThrow(institutionId, studentId);
        ParentStudentLink link = linkRepository.findByIdAndInstitutionId(linkId, institutionId)
                .filter(l -> studentId.equals(l.getStudentId()))
                .orElseThrow(() -> new ResourceNotFoundException("PARENT_LINK_NOT_FOUND", "Parent-student link not found"));
        link.setStatus(ParentStudentLink.Status.INACTIVE);
        linkRepository.save(link);
        if (auditService != null) {
            auditService.record(
                    institutionId, actorUserId, "PARENT_STUDENT_UNLINKED", "ParentStudentLink",
                    link.getId(), AuditLog.AuditLevel.WARNING,
                    "Unlinked parent from student", null, null
            );
        }
    }

    private Student findStudentOrThrow(UUID institutionId, UUID studentId) {
        return studentRepository.findByIdAndInstitutionId(studentId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found in this school"));
    }

    private String buildUniqueUsername(String code, String email) {
        String prefix = StringUtils.hasText(code) ? code.trim().toUpperCase(Locale.ROOT) : "STAR";
        String local = email.split("@")[0].replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (local.length() > 14) local = local.substring(0, 14);
        String base = prefix + "-PAR-" + (local.isEmpty() ? "USER" : local);
        String candidate = base;
        int suffix = 1;
        while (userRepository.existsByUsernameIgnoreCase(candidate)) {
            candidate = base + (++suffix);
        }
        return candidate;
    }

    private String generateTempPassword() {
        StringBuilder sb = new StringBuilder(12);
        sb.append(UPPER.charAt(RANDOM.nextInt(UPPER.length())));
        sb.append(LOWER.charAt(RANDOM.nextInt(LOWER.length())));
        sb.append(DIGITS.charAt(RANDOM.nextInt(DIGITS.length())));
        sb.append(SYMBOLS.charAt(RANDOM.nextInt(SYMBOLS.length())));
        for (int i = 4; i < 12; i++) {
            sb.append(ALL.charAt(RANDOM.nextInt(ALL.length())));
        }
        return sb.toString();
    }
}
