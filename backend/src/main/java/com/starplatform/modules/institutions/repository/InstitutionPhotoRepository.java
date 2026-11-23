package com.starplatform.modules.institutions.repository;

import com.starplatform.modules.institutions.entity.InstitutionPhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InstitutionPhotoRepository extends JpaRepository<InstitutionPhoto, UUID> {

    List<InstitutionPhoto> findAllByInstitutionIdOrderByDisplayOrderAscCreatedAtAsc(UUID institutionId);

    long countByInstitutionId(UUID institutionId);

    Optional<InstitutionPhoto> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
