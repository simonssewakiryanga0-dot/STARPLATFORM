package com.starplatform.modules.auth.dto;

import java.util.List;
import java.util.UUID;

public record AuthenticatedUserDto(
        UUID id,
        String firstName,
        String lastName,
        String username,
        String email,
        String profileImageKey,
        boolean superAdmin,
        List<String> roles,
        List<String> permissions,
        UUID institutionId,
        InstitutionSummaryDto institution
) {
}
