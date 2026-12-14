package com.starplatform.modules.teachers.repository;

import com.starplatform.modules.teachers.entity.Teacher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface TeacherRepository extends JpaRepository<Teacher, UUID> {

        Optional<Teacher> findByIdAndInstitutionId(UUID id, UUID institutionId);

        Optional<Teacher> findByUserIdAndInstitutionId(UUID userId, UUID institutionId);

        boolean existsByInstitutionIdAndStaffNumberIgnoreCase(UUID institutionId, String staffNumber);

        long countByInstitutionId(UUID institutionId);

        long countByInstitutionIdAndEmploymentStatus(UUID institutionId, Teacher.EmploymentStatus status);

        @Query("""
                        SELECT t FROM Teacher t
                        WHERE t.institutionId = :institutionId
                          AND (:status IS NULL OR t.employmentStatus = :status)
                          AND (CAST(:department AS string) IS NULL OR LOWER(t.department) = LOWER(CAST(:department AS string)))
                          AND (CAST(:search AS string) IS NULL
                               OR LOWER(t.firstName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                               OR LOWER(t.lastName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                               OR LOWER(t.staffNumber) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
                        ORDER BY t.createdAt DESC
                        """)
        Page<Teacher> searchByInstitution(
                        @Param("institutionId") UUID institutionId,
                        @Param("status") Teacher.EmploymentStatus status,
                        @Param("department") String department,
                        @Param("search") String search,
                        Pageable pageable);
}
