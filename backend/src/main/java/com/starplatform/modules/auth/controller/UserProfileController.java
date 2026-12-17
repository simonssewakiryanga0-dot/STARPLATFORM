package com.starplatform.modules.auth.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UpdateUserProfileRequest;
import com.starplatform.modules.auth.dto.UserAccountProfileDtos.UserProfileDto;
import com.starplatform.modules.auth.service.UserAccountProfileService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Self-service account profile and profile-picture endpoints for Super Admins and School Admins.
 */
@RestController
@RequestMapping("/api/v1/auth/me")
@Tag(name = "Account Profile", description = "Own profile editing and profile picture management")
public class UserProfileController {

    private final UserAccountProfileService profileService;

    public UserProfileController(UserAccountProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/profile")
    @Operation(summary = "Get current authenticated user profile details")
    public ResponseEntity<ApiResponse<UserProfileDto>> getOwnProfile(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Account profile retrieved",
                profileService.getOwnProfile(principal)
        ));
    }

    @PatchMapping("/profile")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'SCHOOL_ADMIN')")
    @Operation(summary = "Update own Super Admin or School Admin profile (full name, unique email, phone)")
    public ResponseEntity<ApiResponse<UserProfileDto>> updateOwnProfile(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody UpdateUserProfileRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Account profile updated successfully",
                profileService.updateOwnProfile(principal, request)
        ));
    }

    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Upload or replace own profile picture (JPG, PNG, WebP up to 2 MB) for any authenticated user")
    public ResponseEntity<ApiResponse<UserProfileDto>> uploadOwnPhoto(
            @AuthenticationPrincipal StarPrincipal principal,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Profile picture updated successfully",
                profileService.uploadOwnProfilePhoto(principal, file)
        ));
    }

    @DeleteMapping("/photo")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Remove own profile picture for any authenticated user")
    public ResponseEntity<ApiResponse<UserProfileDto>> deleteOwnPhoto(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Profile picture removed successfully",
                profileService.deleteOwnProfilePhoto(principal)
        ));
    }

    @GetMapping("/photo")
    @Operation(summary = "Download current authenticated user's own profile picture")
    public ResponseEntity<Resource> getOwnPhoto(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        UserAccountProfileService.AvatarResource avatar = profileService.loadOwnProfilePhoto(principal);
        return ResponseEntity.ok()
                .contentType(avatar.mediaType())
                .body(avatar.resource());
    }
}
