package com.starplatform.modules.superadmin.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.PageResponse;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.audit.dto.AuditLogDto;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.repository.AuditLogRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.entity.MembershipRole;
import com.starplatform.modules.auth.entity.Role;
import com.starplatform.modules.auth.repository.MembershipRoleRepository;
import com.starplatform.modules.auth.repository.RoleRepository;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.entity.InstitutionMembership;
import com.starplatform.modules.institutions.entity.InstitutionPhoto;
import com.starplatform.modules.institutions.repository.InstitutionMembershipRepository;
import com.starplatform.modules.institutions.repository.InstitutionPhotoRepository;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.CreateSubscriptionRequest;
import com.starplatform.modules.subscriptions.dto.SubscriptionDtos.SubscriptionDto;
import com.starplatform.modules.subscriptions.entity.Subscription;
import com.starplatform.modules.subscriptions.repository.SubscriptionRepository;
import com.starplatform.modules.subscriptions.service.SubscriptionService;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.DashboardSummaryDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionDetailDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.InstitutionPhotoDto;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.RegisterInstitutionRequest;
import com.starplatform.modules.superadmin.dto.SuperAdminDtos.UpdateInstitutionRequest;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Super Administrator platform operations:
 * - Global dashboard metrics
 * - Institution registration, editing, suspension, activation
 * - Original school logo & up to 5 school building photo uploads
 * - Initial School Admin provisioning & subscription assignment
 */
@Service
public class SuperAdminService {

    public static final int MAX_SCHOOL_PHOTOS = 5;

    private final InstitutionRepository institutionRepository;
    private final InstitutionPhotoRepository photoRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final MembershipRoleRepository membershipRoleRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionService subscriptionService;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;
    private final LocalFileStorageService fileStorageService;
    private final PasswordEncoder passwordEncoder;

    public SuperAdminService(
            InstitutionRepository institutionRepository,
            InstitutionPhotoRepository photoRepository,
            InstitutionMembershipRepository membershipRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            MembershipRoleRepository membershipRoleRepository,
            SubscriptionRepository subscriptionRepository,
            SubscriptionService subscriptionService,
            AuditLogRepository auditLogRepository,
            AuditService auditService,
            LocalFileStorageService fileStorageService,
            PasswordEncoder passwordEncoder
    ) {
        this.institutionRepository = institutionRepository;
        this.photoRepository = photoRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.membershipRoleRepository = membershipRoleRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.subscriptionService = subscriptionService;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
        this.fileStorageService = fileStorageService;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryDto getDashboardSummary() {
        long totalInstitutions = institutionRepository.count();
        long activeInstitutions = institutionRepository.countByStatus(Institution.InstitutionStatus.ACTIVE);
        long suspendedInstitutions = institutionRepository.countByStatus(Institution.InstitutionStatus.SUSPENDED);
        long totalUsers = userRepository.count();
        long activeSubscriptions = subscriptionRepository.countByStatus(Subscription.SubscriptionStatus.ACTIVE);
        long todayActivities = auditLogRepository.countByCreatedAtAfter(Instant.now().minus(24, ChronoUnit.HOURS));
        long criticalEvents = auditLogRepository.countByLevel(AuditLog.AuditLevel.CRITICAL);

        List<AuditLogDto> recent = auditLogRepository
                .search(null, null, null, null, PageRequest.of(0, 8))
                .getContent()
                .stream()
                .map(AuditLogDto::from)
                .toList();

        return new DashboardSummaryDto(
                totalInstitutions,
                activeInstitutions,
                suspendedInstitutions,
                totalUsers,
                activeSubscriptions,
                todayActivities,
                criticalEvents,
                recent
        );
    }

    @Transactional
    public InstitutionDetailDto registerInstitution(RegisterInstitutionRequest request, UUID actorUserId) {
        String normalizedCode = request.institutionCode().trim().toUpperCase();
        if (institutionRepository.existsByInstitutionCodeIgnoreCase(normalizedCode)) {
            throw new ConflictException("INSTITUTION_CODE_EXISTS", "Institution code already exists: " + normalizedCode);
        }

        Institution institution = new Institution();
        institution.setInstitutionCode(normalizedCode);
        institution.setInstitutionName(request.institutionName().trim());
        institution.setInstitutionType(request.institutionType());
        institution.setRegistrationNumber(trimOrNull(request.registrationNumber()));
        institution.setMotto(trimOrNull(request.motto()));
        institution.setDescription(trimOrNull(request.description()));
        institution.setEmail(request.email().trim().toLowerCase());
        institution.setPhoneNumber(trimOrNull(request.phoneNumber()));
        institution.setWebsite(trimOrNull(request.website()));
        institution.setPhysicalAddress(trimOrNull(request.physicalAddress()));
        institution.setDistrict(trimOrNull(request.district()));
        institution.setCountryCode(StringUtils.hasText(request.countryCode())
                ? request.countryCode().trim().toUpperCase()
                : "UG");
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);

        Institution saved = institutionRepository.save(institution);

        // Optional initial School Admin creation
        if (StringUtils.hasText(request.adminEmail())) {
            provisionInitialSchoolAdmin(saved, request, actorUserId);
        }

        // Assign requested or default subscription plan
        String planCode = StringUtils.hasText(request.subscriptionPlanCode())
                ? request.subscriptionPlanCode().trim()
                : "STANDARD_UG";
        SubscriptionDto subscriptionDto = subscriptionService.assignSubscription(
                new CreateSubscriptionRequest(
                        saved.getId(),
                        planCode,
                        request.subscriptionDurationDays(),
                        false,
                        "Initial school registration subscription"
                ),
                actorUserId
        );

        auditService.record(
                saved.getId(),
                actorUserId,
                "INSTITUTION_CREATED",
                "Institution",
                saved.getId(),
                AuditLog.AuditLevel.SUCCESS,
                "Registered new institution: " + saved.getInstitutionName(),
                null,
                Map.of("code", saved.getInstitutionCode(), "name", saved.getInstitutionName(), "type", saved.getInstitutionType().name())
        );

        return toDetailDto(saved, subscriptionDto);
    }

    @Transactional(readOnly = true)
    public PageResponse<InstitutionDetailDto> listInstitutions(
            Institution.InstitutionType type,
            Institution.InstitutionStatus status,
            String search,
            Pageable pageable
    ) {
        Page<InstitutionDetailDto> page = institutionRepository
                .search(type, status, trimOrNull(search), pageable)
                .map(inst -> toDetailDto(inst, subscriptionService.getInstitutionSubscription(inst.getId()).orElse(null)));
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public InstitutionDetailDto getInstitutionOverview(UUID institutionId) {
        Institution institution = findInstitutionOrThrow(institutionId);
        SubscriptionDto subscription = subscriptionService.getInstitutionSubscription(institutionId).orElse(null);
        return toDetailDto(institution, subscription);
    }

    @Transactional
    public InstitutionDetailDto updateInstitution(UUID institutionId, UpdateInstitutionRequest request, UUID actorUserId) {
        Institution institution = findInstitutionOrThrow(institutionId);

        if (StringUtils.hasText(request.institutionName())) institution.setInstitutionName(request.institutionName().trim());
        if (request.institutionType() != null) institution.setInstitutionType(request.institutionType());
        if (request.registrationNumber() != null) institution.setRegistrationNumber(trimOrNull(request.registrationNumber()));
        if (request.motto() != null) institution.setMotto(trimOrNull(request.motto()));
        if (request.description() != null) institution.setDescription(trimOrNull(request.description()));
        if (StringUtils.hasText(request.email())) institution.setEmail(request.email().trim().toLowerCase());
        if (request.phoneNumber() != null) institution.setPhoneNumber(trimOrNull(request.phoneNumber()));
        if (request.website() != null) institution.setWebsite(trimOrNull(request.website()));
        if (request.physicalAddress() != null) institution.setPhysicalAddress(trimOrNull(request.physicalAddress()));
        if (request.district() != null) institution.setDistrict(trimOrNull(request.district()));
        if (StringUtils.hasText(request.countryCode())) institution.setCountryCode(request.countryCode().trim().toUpperCase());

        Institution saved = institutionRepository.save(institution);

        auditService.record(
                saved.getId(),
                actorUserId,
                "INSTITUTION_UPDATED",
                "Institution",
                saved.getId(),
                AuditLog.AuditLevel.INFO,
                "Updated institution profile: " + saved.getInstitutionName(),
                null,
                Map.of("name", saved.getInstitutionName(), "email", saved.getEmail())
        );

        return toDetailDto(saved, subscriptionService.getInstitutionSubscription(saved.getId()).orElse(null));
    }

    @Transactional
    public InstitutionDetailDto changeInstitutionStatus(
            UUID institutionId,
            Institution.InstitutionStatus newStatus,
            String reason,
            UUID actorUserId
    ) {
        Institution institution = findInstitutionOrThrow(institutionId);
        Institution.InstitutionStatus oldStatus = institution.getStatus();
        institution.setStatus(newStatus);
        Institution saved = institutionRepository.save(institution);

        AuditLog.AuditLevel level = newStatus == Institution.InstitutionStatus.SUSPENDED
                ? AuditLog.AuditLevel.WARNING
                : AuditLog.AuditLevel.SUCCESS;

        auditService.record(
                saved.getId(),
                actorUserId,
                "INSTITUTION_STATUS_CHANGED",
                "Institution",
                saved.getId(),
                level,
                StringUtils.hasText(reason) ? reason : "Institution status set to " + newStatus,
                Map.of("status", oldStatus.name()),
                Map.of("status", newStatus.name())
        );

        return toDetailDto(saved, subscriptionService.getInstitutionSubscription(saved.getId()).orElse(null));
    }

    @Transactional
    public InstitutionDetailDto uploadInstitutionLogo(UUID institutionId, MultipartFile logoFile, UUID actorUserId) {
        Institution institution = findInstitutionOrThrow(institutionId);
        String oldLogoKey = institution.getLogoKey();
        String newLogoKey = fileStorageService.storeImage("institutions/" + institutionId + "/logo", logoFile);

        institution.setLogoKey(newLogoKey);
        Institution saved = institutionRepository.save(institution);
        fileStorageService.deleteIfExists(oldLogoKey);

        auditService.record(
                saved.getId(),
                actorUserId,
                "INSTITUTION_LOGO_UPDATED",
                "Institution",
                saved.getId(),
                AuditLog.AuditLevel.INFO,
                "Uploaded official school logo",
                null,
                Map.of("logoKey", newLogoKey)
        );

        return toDetailDto(saved, subscriptionService.getInstitutionSubscription(saved.getId()).orElse(null));
    }

    @Transactional
    public InstitutionPhotoDto uploadInstitutionPhoto(
            UUID institutionId,
            MultipartFile photoFile,
            String caption,
            UUID actorUserId
    ) {
        Institution institution = findInstitutionOrThrow(institutionId);
        long existingCount = photoRepository.countByInstitutionId(institutionId);
        if (existingCount >= MAX_SCHOOL_PHOTOS) {
            throw new BusinessValidationException(
                    "MAX_SCHOOL_PHOTOS_REACHED",
                    "An institution can upload a maximum of " + MAX_SCHOOL_PHOTOS + " gallery photos"
            );
        }

        String photoKey = fileStorageService.storeImage("institutions/" + institutionId + "/photos", photoFile);

        InstitutionPhoto photo = new InstitutionPhoto();
        photo.setInstitution(institution);
        photo.setPhotoKey(photoKey);
        photo.setCaption(trimOrNull(caption));
        photo.setDisplayOrder((int) existingCount + 1);
        photo.setUploadedBy(actorUserId);

        InstitutionPhoto saved = photoRepository.save(photo);

        auditService.record(
                institutionId,
                actorUserId,
                "INSTITUTION_PHOTO_UPLOADED",
                "InstitutionPhoto",
                saved.getId(),
                AuditLog.AuditLevel.INFO,
                "Uploaded school photograph",
                null,
                Map.of("photoKey", photoKey)
        );

        return InstitutionPhotoDto.from(saved);
    }

    @Transactional
    public void deleteInstitutionPhoto(UUID institutionId, UUID photoId, UUID actorUserId) {
        InstitutionPhoto photo = photoRepository.findByIdAndInstitutionId(photoId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("PHOTO_NOT_FOUND", "Institution photograph not found"));
        String key = photo.getPhotoKey();
        photoRepository.delete(photo);
        fileStorageService.deleteIfExists(key);

        auditService.record(
                institutionId,
                actorUserId,
                "INSTITUTION_PHOTO_DELETED",
                "InstitutionPhoto",
                photoId,
                AuditLog.AuditLevel.INFO,
                "Deleted school photograph",
                Map.of("photoKey", key),
                null
        );
    }

    private void provisionInitialSchoolAdmin(
            Institution institution,
            RegisterInstitutionRequest request,
            UUID actorUserId
    ) {
        if (!StringUtils.hasText(request.adminPassword())) {
            throw new BusinessValidationException(
                    "ADMIN_PASSWORD_REQUIRED",
                    "Administrator password is required when creating an initial School Admin account"
            );
        }

        String adminEmail = request.adminEmail().trim().toLowerCase();
        Role schoolAdminRole = roleRepository.findByRoleName("SCHOOL_ADMIN")
                .orElseThrow(() -> new IllegalStateException("SCHOOL_ADMIN seed role missing"));

        User adminUser = userRepository.findByEmailIgnoreCase(adminEmail).orElseGet(() -> {
            User created = new User();
            created.setFirstName(StringUtils.hasText(request.adminFirstName()) ? request.adminFirstName().trim() : "School");
            created.setLastName(StringUtils.hasText(request.adminLastName()) ? request.adminLastName().trim() : "Administrator");
            created.setEmail(adminEmail);
            created.setUsername(institution.getInstitutionCode() + "-ADMIN");
            created.setPhoneNumber(trimOrNull(request.adminPhone()));
            created.setPasswordHash(passwordEncoder.encode(request.adminPassword()));
            created.setAccountStatus(User.AccountStatus.ACTIVE);
            created.setEmailVerified(true);
            return userRepository.save(created);
        });

        InstitutionMembership membership = new InstitutionMembership();
        membership.setInstitution(institution);
        membership.setUser(adminUser);
        membership.setMembershipStatus(InstitutionMembership.MembershipStatus.ACTIVE);
        InstitutionMembership savedMembership = membershipRepository.save(membership);

        MembershipRole roleLink = new MembershipRole();
        roleLink.setMembership(savedMembership);
        roleLink.setRole(schoolAdminRole);
        roleLink.setAssignedBy(actorUserId);
        membershipRoleRepository.save(roleLink);
    }

    private Institution findInstitutionOrThrow(UUID institutionId) {
        return institutionRepository.findById(institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("INSTITUTION_NOT_FOUND", "Institution not found"));
    }

    private InstitutionDetailDto toDetailDto(Institution inst, SubscriptionDto subscription) {
        List<InstitutionPhotoDto> photos = photoRepository
                .findAllByInstitutionIdOrderByDisplayOrderAscCreatedAtAsc(inst.getId())
                .stream()
                .map(InstitutionPhotoDto::from)
                .toList();
        long memberCount = membershipRepository.countByInstitutionId(inst.getId());

        return new InstitutionDetailDto(
                inst.getId(),
                inst.getInstitutionCode(),
                inst.getInstitutionName(),
                inst.getInstitutionType().name(),
                inst.getRegistrationNumber(),
                inst.getMotto(),
                inst.getDescription(),
                inst.getEmail(),
                inst.getPhoneNumber(),
                inst.getWebsite(),
                inst.getPhysicalAddress(),
                inst.getDistrict(),
                inst.getCountryCode(),
                inst.getLogoKey(),
                inst.getStatus().name(),
                memberCount,
                photos,
                subscription,
                inst.getCreatedAt(),
                inst.getUpdatedAt()
        );
    }

    private String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
