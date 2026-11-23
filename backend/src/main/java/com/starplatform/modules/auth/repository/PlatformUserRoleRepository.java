package com.starplatform.modules.auth.repository;

import com.starplatform.modules.auth.entity.PlatformUserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PlatformUserRoleRepository extends JpaRepository<PlatformUserRole, UUID> {

    @Query("""
            SELECT pur FROM PlatformUserRole pur
            JOIN FETCH pur.role r
            LEFT JOIN FETCH r.permissions
            WHERE pur.user.id = :userId
            """)
    List<PlatformUserRole> findAllWithRoleAndPermissionsByUserId(@Param("userId") UUID userId);

    boolean existsByRoleRoleName(String roleName);
}
