package com.starplatform.modules.auth.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ConflictException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.exception.UnauthorizedException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.modules.audit.entity.AuditLog;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UpdateUserProfileRequest;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UserProfileDto;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.StarPrincipal;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * Self-service account profile & profile-picture management for Super Admins and School Admins.
 * User identity is derived exclusively from the authenticated StarPrincipal.userId().
 */
@Service
public class UserAccountProfileService {

    public static final long MAX_PROFILE_PHOTO_BYTES = 2L * 1024L * 1024L; // 2 MB

    private final UserRepository userRepository;
    private final LocalFileStorageService fileStorageService;
    private final AuditService auditService;

    public UserAccountProfileService(
            UserRepository userRepository,
            LocalFileStorageService fileStorageService,
            AuditService auditService
    ) {
        this.userRepository = userRepository;
        this.fileStorageService = fileStorageService;
        this.auditService = auditService;
    }

    public record AvatarResource(Resource resource, MediaType mediaType) {
    }

    @Transactional(readOnly = true)
    public UserProfileDto getOwnProfile(StarPrincipal principal) {
        User user = findUserOrThrow(principal);
        return UserProfileDto.from(user, principal);
    }

    @Transactional
    public UserProfileDto updateOwnProfile(StarPrincipal principal, UpdateUserProfileRequest req) {
        User user = findUserOrThrow(principal);

        if (req.fullName() != null) {
            String trimmedFull = req.fullName().trim();
            if (trimmedFull.isEmpty()) {
                throw new BusinessValidationException("INVALID_NAME", "Full name cannot be blank");
            }
            String[] parts = trimmedFull.split("\\s+", 2);
            user.setFirstName(parts[0]);
            user.setLastName(parts.length > 1 ? parts[1] : "");
        } else {
            if (req.firstName() != null) {
                if (!StringUtils.hasText(req.firstName())) {
                    throw new BusinessValidationException("INVALID_NAME", "First name cannot be blank");
                }
                user.setFirstName(req.firstName().trim());
            }
            if (req.lastName() != null) {
                user.setLastName(req.lastName().trim());
            }
        }

        if (req.email() != null) {
            String normalizedEmail = req.email().trim().toLowerCase();
            if (!StringUtils.hasText(normalizedEmail)) {
                throw new BusinessValidationException("INVALID_EMAIL", "Email address cannot be blank");
            }
            if (userRepository.existsByEmailIgnoreCaseAndIdNot(normalizedEmail, user.getId())) {
                throw new ConflictException("EMAIL_ALREADY_IN_USE", "That email address is already registered to another account");
            }
            user.setEmail(normalizedEmail);
        }

        if (req.phoneNumber() != null) {
            user.setPhoneNumber(StringUtils.hasText(req.phoneNumber()) ? req.phoneNumber().trim() : null);
        }

        User saved = userRepository.save(user);
        auditService.record(principal.institutionId(), user.getId(), "USER_PROFILE_UPDATED", "User",
                user.getId(), AuditLog.AuditLevel.INFO, "Updated own administrator profile", null, null);
        return UserProfileDto.from(saved, principal);
    }

    @Transactional
    public UserProfileDto uploadOwnProfilePhoto(StarPrincipal principal, MultipartFile file) {
        User user = findUserOrThrow(principal);
        String oldKey = user.getProfileImageKey();
        String newKey = fileStorageService.storeImage(
                "users/" + user.getId() + "/avatar",
                file,
                MAX_PROFILE_PHOTO_BYTES
        );
        user.setProfileImageKey(newKey);
        User saved = userRepository.save(user);
        fileStorageService.deleteIfExists(oldKey);

        auditService.record(principal.institutionId(), user.getId(), "USER_PROFILE_PHOTO_UPDATED", "User",
                user.getId(), AuditLog.AuditLevel.INFO, "Updated own profile picture", null,
                Map.of("profileImageKey", newKey));
        return UserProfileDto.from(saved, principal);
    }

    @Transactional
    public UserProfileDto deleteOwnProfilePhoto(StarPrincipal principal) {
        User user = findUserOrThrow(principal);
        String oldKey = user.getProfileImageKey();
        if (!StringUtils.hasText(oldKey)) {
            throw new ResourceNotFoundException("PROFILE_PHOTO_NOT_FOUND", "No profile picture is currently uploaded");
        }
        user.setProfileImageKey(null);
        User saved = userRepository.save(user);
        fileStorageService.deleteIfExists(oldKey);

        auditService.record(principal.institutionId(), user.getId(), "USER_PROFILE_PHOTO_REMOVED", "User",
                user.getId(), AuditLog.AuditLevel.WARNING, "Removed own profile picture", null, null);
        return UserProfileDto.from(saved, principal);
    }

    @Transactional(readOnly = true)
    public AvatarResource loadOwnProfilePhoto(StarPrincipal principal) {
        User user = findUserOrThrow(principal);
        if (!StringUtils.hasText(user.getProfileImageKey())) {
            throw new ResourceNotFoundException("PROFILE_PHOTO_NOT_FOUND", "No profile picture is currently uploaded");
        }
        String key = user.getProfileImageKey();
        return new AvatarResource(
                fileStorageService.loadAsResource(key),
                fileStorageService.detectMediaType(key)
        );
    }

    private User findUserOrThrow(StarPrincipal principal) {
        return userRepository.findById(principal.userId())
                .orElseThrow(() -> new UnauthorizedException("Authenticated user account not found"));
    }
}
