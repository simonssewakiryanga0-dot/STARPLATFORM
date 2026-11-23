package com.starplatform.modules.support.repository;

import com.starplatform.modules.support.entity.SupportTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, UUID> {
    List<SupportTicket> findAllByOrderByCreatedAtDesc();
    List<SupportTicket> findAllByInstitutionIdOrderByCreatedAtDesc(UUID institutionId);
    List<SupportTicket> findAllByRequesterUserIdOrderByCreatedAtDesc(UUID requesterUserId);
}
