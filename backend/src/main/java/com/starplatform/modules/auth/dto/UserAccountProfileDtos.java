package com.starplatform.modules.auth.dto;

import com.starplatform.modules.users.entity.User;
import com.starplatform.security.StarPrincipal;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class UserAccountProfileDtos {

    private UserAccountProfileDtos() {
    }

    public record UpdateUserProfileRequest(
            @Size(max = 200) String fullName,
            @Size(max = 100) String firstName,
            @Size(max = 100) String lastName,
            @Email(message = "Please enter a valid email address") @Size(max = 255) String email,
            @Size(max = 30) String phoneNumber
    ) {
    }

    public record UserProfileDto(
            UUID id,
            String firstName,
            String lastName,
            String fullName,
            String username,
            String email,
            String phoneNumber,
            String profileImageKey,
            boolean superAdmin,
            List<String> roles,
            UUID institutionId
    ) {
        public static UserProfileDto from(User user, StarPrincipal principal) {
            String full = (user.getFirstName() + " " + user.getLastName()).trim();
            return new UserProfileDto(
                    user.getId(),
                    user.getFirstName(),
                    user.getLastName(),
                    full,
                    user.getUsername(),
                    user.getEmail(),
                    user.getPhoneNumber(),
                    user.getProfileImageKey(),
                    principal.superAdmin(),
                    principal.roles(),
                    principal.institutionId()
            );
        }
    }
}
