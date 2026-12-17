package com.starplatform.modules.institutions.entity;

import com.starplatform.common.entity.BaseAuditEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Registered educational institution (Primary, Secondary, Vocational, Technical, College, University).
 */
@Entity
@Table(name = "institutions")
public class Institution extends BaseAuditEntity {

    public enum InstitutionType {
        PRIMARY, SECONDARY, VOCATIONAL, TECHNICAL, COLLEGE, UNIVERSITY
    }

    public enum InstitutionStatus {
        PENDING, ACTIVE, SUSPENDED, INACTIVE
    }

    @Column(name = "institution_code", nullable = false, length = 50)
    private String institutionCode;

    @Column(name = "institution_name", nullable = false, length = 255)
    private String institutionName;

    @Column(name = "short_name", length = 80)
    private String shortName;

    @Enumerated(EnumType.STRING)
    @Column(name = "institution_type", nullable = false, length = 50)
    private InstitutionType institutionType;

    @Column(name = "registration_number", length = 100)
    private String registrationNumber;

    @Column(name = "motto", length = 255)
    private String motto;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "phone_number", length = 30)
    private String phoneNumber;

    @Column(name = "website", length = 255)
    private String website;

    @Column(name = "physical_address", columnDefinition = "TEXT")
    private String physicalAddress;

    @Column(name = "district", length = 100)
    private String district;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "country_code", nullable = false, length = 2, columnDefinition = "CHAR(2)")
    private String countryCode = "UG";

    @Column(name = "logo_key", columnDefinition = "TEXT")
    private String logoKey;

    @Column(name = "primary_color", nullable = false, length = 7)
    private String primaryColor = "#0d47a1";

    @Column(name = "secondary_color", nullable = false, length = 7)
    private String secondaryColor = "#d50000";

    @Column(name = "login_accent_color", nullable = false, length = 7)
    private String loginAccentColor = "#041d4d";

    @Column(name = "timezone", nullable = false, length = 60)
    private String timezone = "Africa/Kampala";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InstitutionStatus status = InstitutionStatus.ACTIVE;

    @Column(name = "flutterwave_subaccount_id", length = 120)
    private String flutterwaveSubaccountId;

    @Column(name = "settlement_bank_name", length = 120)
    private String settlementBankName;

    @Column(name = "settlement_account_masked", length = 60)
    private String settlementAccountMasked;

    @Column(name = "platform_fee_percent", nullable = false, precision = 5, scale = 2)
    private java.math.BigDecimal platformFeePercent = java.math.BigDecimal.ZERO;

    public String getInstitutionCode() { return institutionCode; }
    public void setInstitutionCode(String institutionCode) { this.institutionCode = institutionCode; }

    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }

    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }

    public InstitutionType getInstitutionType() { return institutionType; }
    public void setInstitutionType(InstitutionType institutionType) { this.institutionType = institutionType; }

    public String getRegistrationNumber() { return registrationNumber; }
    public void setRegistrationNumber(String registrationNumber) { this.registrationNumber = registrationNumber; }

    public String getMotto() { return motto; }
    public void setMotto(String motto) { this.motto = motto; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }

    public String getPhysicalAddress() { return physicalAddress; }
    public void setPhysicalAddress(String physicalAddress) { this.physicalAddress = physicalAddress; }

    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }

    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }

    public String getLogoKey() { return logoKey; }
    public void setLogoKey(String logoKey) { this.logoKey = logoKey; }

    public String getPrimaryColor() { return primaryColor; }
    public void setPrimaryColor(String primaryColor) { this.primaryColor = primaryColor; }

    public String getSecondaryColor() { return secondaryColor; }
    public void setSecondaryColor(String secondaryColor) { this.secondaryColor = secondaryColor; }

    public String getLoginAccentColor() { return loginAccentColor; }
    public void setLoginAccentColor(String loginAccentColor) { this.loginAccentColor = loginAccentColor; }

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public InstitutionStatus getStatus() { return status; }
    public void setStatus(InstitutionStatus status) { this.status = status; }

    public String getFlutterwaveSubaccountId() { return flutterwaveSubaccountId; }
    public void setFlutterwaveSubaccountId(String flutterwaveSubaccountId) { this.flutterwaveSubaccountId = flutterwaveSubaccountId; }

    public String getSettlementBankName() { return settlementBankName; }
    public void setSettlementBankName(String settlementBankName) { this.settlementBankName = settlementBankName; }

    public String getSettlementAccountMasked() { return settlementAccountMasked; }
    public void setSettlementAccountMasked(String settlementAccountMasked) { this.settlementAccountMasked = settlementAccountMasked; }

    public java.math.BigDecimal getPlatformFeePercent() { return platformFeePercent; }
    public void setPlatformFeePercent(java.math.BigDecimal platformFeePercent) { this.platformFeePercent = platformFeePercent; }
}
