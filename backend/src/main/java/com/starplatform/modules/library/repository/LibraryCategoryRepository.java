package com.starplatform.modules.library.repository;

import com.starplatform.modules.library.entity.LibraryCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LibraryCategoryRepository extends JpaRepository<LibraryCategory, UUID> {
    List<LibraryCategory> findAllByInstitutionIdOrderByCategoryNameAsc(UUID institutionId);
}
