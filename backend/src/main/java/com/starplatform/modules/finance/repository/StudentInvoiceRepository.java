package com.starplatform.modules.finance.repository;

import com.starplatform.modules.finance.entity.StudentInvoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudentInvoiceRepository extends JpaRepository<StudentInvoice, UUID> {
    List<StudentInvoice> findAllByInstitutionIdOrderByCreatedAtDesc(UUID institutionId);
    List<StudentInvoice> findAllByInstitutionIdAndStudentIdOrderByCreatedAtDesc(UUID institutionId, UUID studentId);
    Optional<StudentInvoice> findByIdAndInstitutionId(UUID id, UUID institutionId);
    long countByInstitutionId(UUID institutionId);
}
