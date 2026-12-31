package com.starplatform.modules.support.service;

import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.repository.NotificationRepository;
import com.starplatform.modules.support.controller.SupportTicketController.CreateTicketRequest;
import com.starplatform.modules.support.controller.SupportTicketController.UpdateTicketStatusRequest;
import com.starplatform.modules.support.dto.SupportTicketDto;
import com.starplatform.modules.support.entity.SupportTicket;
import com.starplatform.modules.support.repository.SupportTicketRepository;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.StarPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.Year;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * RLS-aware transactional service for support ticket submission, listing, and Super Admin resolution.
 * Runs inside a @Transactional boundary so RlsTransactionAspect applies tenant/user/super-admin
 * session variables before any repository query or insert executes under PostgreSQL forced RLS.
 *
 * Responses are enriched with batch-loaded requester and institution display names (zero N+1 queries)
 * while preserving every original SupportTicket JSON field for full backward compatibility.
 */
@Service
public class SupportTicketService {

    private final SupportTicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final InstitutionRepository institutionRepository;
    private final NotificationRepository notificationRepository;

    public SupportTicketService(
            SupportTicketRepository ticketRepository,
            UserRepository userRepository,
            InstitutionRepository institutionRepository,
            NotificationRepository notificationRepository
    ) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.institutionRepository = institutionRepository;
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public SupportTicketDto createTicket(StarPrincipal principal, CreateTicketRequest req) {
        SupportTicket ticket = new SupportTicket();
        ticket.setReferenceNumber(generateReferenceNumber());
        ticket.setInstitutionId(principal.institutionId());
        ticket.setRequesterUserId(principal.userId());
        ticket.setCategory(req.category().trim());
        ticket.setSubject(req.subject().trim());
        ticket.setDescription(req.description().trim());
        ticket.setPriority(req.priority() != null ? req.priority() : SupportTicket.Priority.NORMAL);
        ticket.setStatus(SupportTicket.Status.OPEN);
        SupportTicket saved = ticketRepository.save(ticket);

        String requesterName = buildFullName(principal.firstName(), principal.lastName(), principal.email());
        String institutionName = resolveInstitutionName(saved.getInstitutionId());
        return SupportTicketDto.fromEntity(saved, requesterName, principal.email(), institutionName, null);
    }

    @Transactional(readOnly = true)
    public List<SupportTicketDto> listTickets(StarPrincipal principal) {
        List<SupportTicket> tickets;
        if (principal.superAdmin()) {
            tickets = ticketRepository.findAllByOrderByCreatedAtDesc();
        } else {
            boolean isSchoolManager = (principal.roles() != null && principal.roles().stream()
                    .anyMatch(r -> "SCHOOL_ADMIN".equalsIgnoreCase(r) || "HEAD_TEACHER".equalsIgnoreCase(r) || "PRINCIPAL".equalsIgnoreCase(r)))
                    || (principal.permissions() != null && principal.permissions().contains("support.manage"));
            if (isSchoolManager && principal.institutionId() != null) {
                tickets = ticketRepository.findAllByInstitutionIdOrderByCreatedAtDesc(principal.institutionId());
            } else {
                tickets = ticketRepository.findAllByRequesterUserIdOrderByCreatedAtDesc(principal.userId());
            }
        }
        return enrichTickets(tickets);
    }

    @Transactional
    public SupportTicketDto updateStatus(UUID actorUserId, UUID ticketId, UpdateTicketStatusRequest req) {
        SupportTicket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Support ticket not found"));
        ticket.setStatus(req.status());
        ticket.setAssignedOfficer(actorUserId);
        String trimmedNotes = req.resolutionNotes() != null ? req.resolutionNotes().trim() : null;
        if (trimmedNotes != null) {
            ticket.setResolutionNotes(trimmedNotes);
        }
        if (req.status() == SupportTicket.Status.RESOLVED || req.status() == SupportTicket.Status.CLOSED) {
            ticket.setResolvedAt(Instant.now());
        }
        SupportTicket saved = ticketRepository.save(ticket);

        // Notify the original requester whenever a ticket status or resolution note is updated
        // by a support officer / Super Admin (different from the requester).
        if (!saved.getRequesterUserId().equals(actorUserId)) {
            Notification notice = new Notification();
            notice.setInstitutionId(saved.getInstitutionId());
            notice.setUserId(saved.getRequesterUserId());
            notice.setTargetAudience("USER");
            notice.setNotificationType("SUPPORT_UPDATE");
            notice.setPriority(saved.getPriority() == SupportTicket.Priority.URGENT ? "HIGH" : "NORMAL");
            notice.setTitle("Support Ticket Updated (" + saved.getReferenceNumber() + ")");
            String statusLabel = saved.getStatus().name().replace('_', ' ');
            notice.setMessage(trimmedNotes != null && !trimmedNotes.isEmpty()
                    ? "Status: " + statusLabel + " — " + trimmedNotes
                    : "Your support ticket \"" + saved.getSubject() + "\" is now " + statusLabel + ".");
            notice.setCreatedBy(actorUserId);
            notificationRepository.save(notice);
        }

        return enrichTickets(List.of(saved)).get(0);
    }

    private List<SupportTicketDto> enrichTickets(List<SupportTicket> tickets) {
        if (tickets == null || tickets.isEmpty()) {
            return Collections.emptyList();
        }

        Set<UUID> userIds = new HashSet<>();
        Set<UUID> institutionIds = new HashSet<>();
        for (SupportTicket t : tickets) {
            if (t.getRequesterUserId() != null) {
                userIds.add(t.getRequesterUserId());
            }
            if (t.getAssignedOfficer() != null) {
                userIds.add(t.getAssignedOfficer());
            }
            if (t.getInstitutionId() != null) {
                institutionIds.add(t.getInstitutionId());
            }
        }

        Map<UUID, User> usersById = loadUsersById(userIds);
        Map<UUID, String> institutionNamesById = loadInstitutionNamesById(institutionIds);

        return tickets.stream().map(t -> {
            User requester = usersById.get(t.getRequesterUserId());
            String requesterName = requester != null
                    ? buildFullName(requester.getFirstName(), requester.getLastName(), requester.getEmail())
                    : "Platform User";
            String requesterEmail = requester != null ? requester.getEmail() : null;

            User officer = t.getAssignedOfficer() != null ? usersById.get(t.getAssignedOfficer()) : null;
            String officerName = officer != null
                    ? buildFullName(officer.getFirstName(), officer.getLastName(), officer.getEmail())
                    : null;

            String institutionName = t.getInstitutionId() != null
                    ? institutionNamesById.getOrDefault(t.getInstitutionId(), "Unknown School")
                    : "Platform";

            return SupportTicketDto.fromEntity(t, requesterName, requesterEmail, institutionName, officerName);
        }).toList();
    }

    private Map<UUID, User> loadUsersById(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, User> map = new HashMap<>();
        for (User u : userRepository.findAllById(ids)) {
            map.put(u.getId(), u);
        }
        return map;
    }

    private Map<UUID, String> loadInstitutionNamesById(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<UUID, String> map = new HashMap<>();
        for (Institution i : institutionRepository.findAllById(ids)) {
            map.put(i.getId(), i.getInstitutionName());
        }
        return map;
    }

    private String resolveInstitutionName(UUID institutionId) {
        if (institutionId == null) {
            return "Platform";
        }
        return institutionRepository.findById(institutionId)
                .map(Institution::getInstitutionName)
                .orElse(null);
    }

    private String buildFullName(String firstName, String lastName, String fallbackEmail) {
        String first = firstName != null ? firstName.trim() : "";
        String last = lastName != null ? lastName.trim() : "";
        String full = (first + " " + last).trim();
        if (!full.isEmpty()) {
            return full;
        }
        return fallbackEmail != null ? fallbackEmail : "Platform User";
    }

    private String generateReferenceNumber() {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return "SP-" + Year.now().getValue() + "-" + token;
    }
}
