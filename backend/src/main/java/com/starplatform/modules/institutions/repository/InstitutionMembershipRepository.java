package com.starplatform.modules.institutions.repository;

import com.starplatform.modules.institutions.entity.InstitutionMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InstitutionMembershipRepository extends JpaRepository<InstitutionMembership, UUID> {

    @Query("""
            SELECT m FROM InstitutionMembership m
            JOIN FETCH m.institution
            WHERE m.user.id = :userId
              AND m.membershipStatus = :status
            """)
    List<InstitutionMembership> findByUserIdAndStatusWithInstitution(
            @Param("userId") UUID userId,
            @Param("status") InstitutionMembership.MembershipStatus status
    );

    @Query("""
            SELECT m FROM InstitutionMembership m
            JOIN FETCH m.institution
            WHERE m.user.id = :userId
              AND m.institution.id = :institutionId
            """)
    Optional<InstitutionMembership> findByUserIdAndInstitutionIdWithInstitution(
            @Param("userId") UUID userId,
            @Param("institutionId") UUID institutionId
    );

    long countByInstitutionId(UUID institutionId);
}
