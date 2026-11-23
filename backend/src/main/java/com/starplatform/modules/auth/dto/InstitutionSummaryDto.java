package com.starplatform.modules.auth.dto;

import com.starplatform.modules.institutions.entity.Institution;

import java.util.UUID;

/**
 * Own-school branding details returned to an authenticated institutional user.
 * Never includes platform totals or other schools' data.
 */
public record InstitutionSummaryDto(
        UUID id,
        String code,
        String name,
        String type,
        String motto,
        String district,
        String countryCode,
        String logoKey,
        String email,
        String phoneNumber,
        String website
) {

    public static InstitutionSummaryDto from(Institution inst) {
        return new InstitutionSummaryDto(
                inst.getId(),
                inst.getInstitutionCode(),
                inst.getInstitutionName(),
                inst.getInstitutionType().name(),
                inst.getMotto(),
                inst.getDistrict(),
                inst.getCountryCode(),
                inst.getLogoKey(),
                inst.getEmail(),
                inst.getPhoneNumber(),
                inst.getWebsite()
        );
    }
}
