package com.starplatform.modules.students.repository;

import com.starplatform.modules.students.entity.Student;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface StudentRepository extends JpaRepository<Student, UUID> {

    Optional<Student> findByIdAndInstitutionId(UUID id, UUID institutionId);

    boolean existsByInstitutionIdAndAdmissionNumberIgnoreCase(UUID institutionId, String admissionNumber);

    long countByInstitutionId(UUID institutionId);

    long countByInstitutionIdAndStatus(UUID institutionId, Student.Status status);

    @Query("""
            SELECT s FROM Student s
            WHERE s.institutionId = :institutionId
              AND (:status IS NULL OR s.status = :status)
              AND (:search IS NULL
                   OR LOWER(s.firstName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(s.lastName) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(s.admissionNumber) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY s.createdAt DESC
            """)
    Page<Student> searchByInstitution(
            @Param("institutionId") UUID institutionId,
            @Param("status") Student.Status status,
            @Param("search") String search,
            Pageable pageable
    );
}
