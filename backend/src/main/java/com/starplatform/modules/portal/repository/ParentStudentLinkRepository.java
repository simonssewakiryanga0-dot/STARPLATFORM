package com.starplatform.modules.portal.repository;

import com.starplatform.modules.portal.entity.ParentStudentLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ParentStudentLinkRepository extends JpaRepository<ParentStudentLink, UUID> {

    List<ParentStudentLink> findAllByInstitutionIdAndParentUserIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
            UUID institutionId,
            UUID parentUserId,
            ParentStudentLink.Status status
    );

    boolean existsByInstitutionIdAndParentUserIdAndStudentIdAndStatus(
            UUID institutionId,
            UUID parentUserId,
            UUID studentId,
            ParentStudentLink.Status status
    );

    Optional<ParentStudentLink> findByInstitutionIdAndParentUserIdAndStudentId(
            UUID institutionId,
            UUID parentUserId,
            UUID studentId
    );

    List<ParentStudentLink> findAllByInstitutionIdAndStudentIdAndStatusOrderByPrimaryGuardianDescCreatedAtAsc(
            UUID institutionId,
            UUID studentId,
            ParentStudentLink.Status status
    );

    Optional<ParentStudentLink> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
