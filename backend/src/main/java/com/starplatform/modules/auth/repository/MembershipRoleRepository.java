package com.starplatform.modules.auth.repository;

import com.starplatform.modules.auth.entity.MembershipRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface MembershipRoleRepository extends JpaRepository<MembershipRole, UUID> {

    @Query("""
            SELECT mr FROM MembershipRole mr
            JOIN FETCH mr.role r
            LEFT JOIN FETCH r.permissions
            WHERE mr.membership.id = :membershipId
            """)
    List<MembershipRole> findAllWithRoleAndPermissionsByMembershipId(@Param("membershipId") UUID membershipId);
}
