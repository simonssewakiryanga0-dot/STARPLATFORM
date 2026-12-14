package com.starplatform.modules.students.repository;

import com.starplatform.modules.students.entity.Student;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentRepository extends JpaRepository<Student, UUID> {

    Optional<Student> findByIdAndInstitutionId(UUID id, UUID institutionId);

    Optional<Student> findByUserIdAndInstitutionId(UUID userId, UUID institutionId);

    List<Student> findAllByInstitutionIdAndIdIn(UUID institutionId, Collection<UUID> ids);

    boolean existsByInstitutionIdAndAdmissionNumberIgnoreCase(UUID institutionId, String admissionNumber);

    long countByInstitutionId(UUID institutionId);

    long countByInstitutionIdAndStatus(UUID institutionId, Student.Status status);

    @Query("""
            SELECT s FROM Student s
            WHERE s.institutionId = :institutionId
              AND (:status IS NULL OR s.status = :status)
              AND (CAST(:search AS string) IS NULL
                   OR LOWER(s.firstName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                   OR LOWER(s.lastName) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%'))
                   OR LOWER(s.admissionNumber) LIKE LOWER(CONCAT('%', CAST(:search AS string), '%')))
            ORDER BY s.createdAt DESC
            """)
    Page<Student> searchByInstitution(
            @Param("institutionId") UUID institutionId,
            @Param("status") Student.Status status,
            @Param("search") String search,
            Pageable pageable
    );
}
