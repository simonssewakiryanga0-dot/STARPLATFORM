package com.starplatform.modules.finance.repository;

import com.starplatform.modules.finance.entity.StudentPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentPaymentRepository extends JpaRepository<StudentPayment, UUID> {
    List<StudentPayment> findAllByInstitutionIdOrderByPaymentDateDescCreatedAtDesc(UUID institutionId);
    List<StudentPayment> findAllByInstitutionIdAndStudentIdOrderByPaymentDateDescCreatedAtDesc(UUID institutionId, UUID studentId);
    Optional<StudentPayment> findByIdAndInstitutionId(UUID id, UUID institutionId);
    Optional<StudentPayment> findByInstitutionIdAndIdempotencyKey(UUID institutionId, String idempotencyKey);
    long countByInstitutionId(UUID institutionId);
}
