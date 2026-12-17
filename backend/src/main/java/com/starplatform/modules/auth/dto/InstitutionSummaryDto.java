package com.starplatform.modules.auth.dto;

import com.starplatform.modules.institutions.entity.Institution;

import java.util.UUID;

/**
 * Own-school identity and branding details returned to an authenticated institutional user.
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
        String website,
        String shortName,
        String physicalAddress,
        String description,
        String primaryColor,
        String secondaryColor,
        String loginAccentColor
) {

    public InstitutionSummaryDto(
            UUID id, String code, String name, String type, String motto,
            String district, String countryCode, String logoKey,
            String email, String phoneNumber, String website
    ) {
        this(id, code, name, type, motto, district, countryCode, logoKey,
                email, phoneNumber, website, null, null, null, "#0d47a1", "#d50000", "#041d4d");
    }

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
                inst.getWebsite(),
                inst.getShortName(),
                inst.getPhysicalAddress(),
                inst.getDescription(),
                inst.getPrimaryColor(),
                inst.getSecondaryColor(),
                inst.getLoginAccentColor()
        );
    }
}
