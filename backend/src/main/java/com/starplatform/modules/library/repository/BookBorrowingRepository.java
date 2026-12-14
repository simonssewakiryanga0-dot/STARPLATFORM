package com.starplatform.modules.library.repository;

import com.starplatform.modules.library.entity.BookBorrowing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookBorrowingRepository extends JpaRepository<BookBorrowing, UUID> {
    List<BookBorrowing> findAllByInstitutionIdOrderByIssueDateDescCreatedAtDesc(UUID institutionId);
    List<BookBorrowing> findAllByInstitutionIdAndStudentIdOrderByIssueDateDescCreatedAtDesc(UUID institutionId, UUID studentId);
    Optional<BookBorrowing> findByIdAndInstitutionId(UUID id, UUID institutionId);
}
