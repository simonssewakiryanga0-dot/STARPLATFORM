package com.starplatform.modules.support.service;

import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.support.controller.SupportTicketController.CreateTicketRequest;
import com.starplatform.modules.support.controller.SupportTicketController.UpdateTicketStatusRequest;
import com.starplatform.modules.support.entity.SupportTicket;
import com.starplatform.modules.support.repository.SupportTicketRepository;
import com.starplatform.security.StarPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.UUID;

/**
 * RLS-aware transactional service for support ticket submission, listing, and Super Admin resolution.
 * Runs inside a @Transactional boundary so RlsTransactionAspect applies tenant/user/super-admin
 * session variables before any repository query or insert executes under PostgreSQL forced RLS.
 */
@Service
public class SupportTicketService {

    private final SupportTicketRepository ticketRepository;

    public SupportTicketService(SupportTicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Transactional
    public SupportTicket createTicket(StarPrincipal principal, CreateTicketRequest req) {
        SupportTicket ticket = new SupportTicket();
        ticket.setReferenceNumber(generateReferenceNumber());
        ticket.setInstitutionId(principal.institutionId());
        ticket.setRequesterUserId(principal.userId());
        ticket.setCategory(req.category().trim());
        ticket.setSubject(req.subject().trim());
        ticket.setDescription(req.description().trim());
        ticket.setPriority(req.priority() != null ? req.priority() : SupportTicket.Priority.NORMAL);
        ticket.setStatus(SupportTicket.Status.OPEN);
        return ticketRepository.save(ticket);
    }

    @Transactional(readOnly = true)
    public List<SupportTicket> listTickets(StarPrincipal principal) {
        if (principal.superAdmin()) {
            return ticketRepository.findAllByOrderByCreatedAtDesc();
        }
        boolean isSchoolManager = (principal.roles() != null && principal.roles().stream()
                .anyMatch(r -> "SCHOOL_ADMIN".equalsIgnoreCase(r) || "HEAD_TEACHER".equalsIgnoreCase(r) || "PRINCIPAL".equalsIgnoreCase(r)))
                || (principal.permissions() != null && principal.permissions().contains("support.manage"));
        if (isSchoolManager && principal.institutionId() != null) {
            return ticketRepository.findAllByInstitutionIdOrderByCreatedAtDesc(principal.institutionId());
        }
        return ticketRepository.findAllByRequesterUserIdOrderByCreatedAtDesc(principal.userId());
    }

    @Transactional
    public SupportTicket updateStatus(UUID actorUserId, UUID ticketId, UpdateTicketStatusRequest req) {
        SupportTicket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Support ticket not found"));
        ticket.setStatus(req.status());
        ticket.setAssignedOfficer(actorUserId);
        if (req.resolutionNotes() != null) {
            ticket.setResolutionNotes(req.resolutionNotes().trim());
        }
        if (req.status() == SupportTicket.Status.RESOLVED || req.status() == SupportTicket.Status.CLOSED) {
            ticket.setResolvedAt(Instant.now());
        }
        return ticketRepository.save(ticket);
    }

    private String generateReferenceNumber() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "SP-" + Year.now().getValue() + "-" + token;
    }
}
