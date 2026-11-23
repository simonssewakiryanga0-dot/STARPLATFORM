package com.starplatform.modules.library.repository;

import com.starplatform.modules.library.entity.LibraryResource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LibraryResourceRepository extends JpaRepository<LibraryResource, UUID> {
    List<LibraryResource> findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(UUID institutionId, String status);
    Optional<LibraryResource> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
