package com.starplatform.modules.institutions.repository;

import com.starplatform.modules.institutions.entity.InstitutionSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InstitutionSettingRepository extends JpaRepository<InstitutionSetting, UUID> {
    List<InstitutionSetting> findAllByInstitutionId(UUID institutionId);
    Optional<InstitutionSetting> findByInstitutionIdAndSettingKey(UUID institutionId, String settingKey);
}
