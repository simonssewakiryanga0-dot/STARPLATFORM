package com.starplatform.modules.academic.repository;

import com.starplatform.modules.academic.entity.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubjectRepository extends JpaRepository<Subject, UUID> {
    List<Subject> findAllByInstitutionIdOrderBySubjectNameAsc(UUID institutionId);
    Optional<Subject> findByIdAndInstitutionId(UUID id, UUID institutionId);
    boolean existsByInstitutionIdAndSubjectCodeIgnoreCase(UUID institutionId, String subjectCode);
    long countByInstitutionIdAndStatus(UUID institutionId, Subject.Status status);
}
