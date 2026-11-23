package com.starplatform.modules.finance.repository;

import com.starplatform.modules.finance.entity.SchoolExpense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SchoolExpenseRepository extends JpaRepository<SchoolExpense, UUID> {
    List<SchoolExpense> findAllByInstitutionIdOrderByExpenseDateDescCreatedAtDesc(UUID institutionId);
}
