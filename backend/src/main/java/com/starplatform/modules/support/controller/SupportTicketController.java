package com.starplatform.modules.support.controller;

import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.support.entity.SupportTicket;
import com.starplatform.modules.support.repository.SupportTicketRepository;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/support/tickets")
@Tag(name = "Help & Support", description = "Support ticket submission and Super Admin resolution")
public class SupportTicketController {

    private final SupportTicketRepository ticketRepository;

    public SupportTicketController(SupportTicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    public record CreateTicketRequest(
            @NotBlank @Size(max = 80) String category,
            @NotBlank @Size(max = 200) String subject,
            @NotBlank String description,
            SupportTicket.Priority priority
    ) {
    }

    public record UpdateTicketStatusRequest(
            @NotNull SupportTicket.Status status,
            String resolutionNotes
    ) {
    }

    @PostMapping
    @Operation(summary = "Submit a new support ticket")
    public ResponseEntity<ApiResponse<SupportTicket>> createTicket(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateTicketRequest req
    ) {
        long nextSeq = ticketRepository.count() + 1001;
        SupportTicket ticket = new SupportTicket();
        ticket.setReferenceNumber("SP-" + nextSeq);
        ticket.setInstitutionId(principal.institutionId());
        ticket.setRequesterUserId(principal.userId());
        ticket.setCategory(req.category().trim());
        ticket.setSubject(req.subject().trim());
        ticket.setDescription(req.description().trim());
        ticket.setPriority(req.priority() != null ? req.priority() : SupportTicket.Priority.NORMAL);
        ticket.setStatus(SupportTicket.Status.OPEN);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Support ticket submitted", ticketRepository.save(ticket)));
    }

    @GetMapping
    @Operation(summary = "List authorized support tickets (Super Admin sees all; schools see own school only)")
    public ResponseEntity<ApiResponse<List<SupportTicket>>> listTickets(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        List<SupportTicket> tickets;
        if (principal.superAdmin()) {
            tickets = ticketRepository.findAllByOrderByCreatedAtDesc();
        } else if (principal.institutionId() != null) {
            tickets = ticketRepository.findAllByInstitutionIdOrderByCreatedAtDesc(principal.institutionId());
        } else {
            tickets = ticketRepository.findAllByRequesterUserIdOrderByCreatedAtDesc(principal.userId());
        }
        return ResponseEntity.ok(ApiResponse.ok("Support tickets retrieved", tickets));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('support.manage')")
    @Operation(summary = "Update support ticket status and resolution notes")
    public ResponseEntity<ApiResponse<SupportTicket>> updateStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTicketStatusRequest req
    ) {
        SupportTicket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("TICKET_NOT_FOUND", "Support ticket not found"));
        ticket.setStatus(req.status());
        ticket.setAssignedOfficer(principal.userId());
        if (req.resolutionNotes() != null) {
            ticket.setResolutionNotes(req.resolutionNotes().trim());
        }
        if (req.status() == SupportTicket.Status.RESOLVED || req.status() == SupportTicket.Status.CLOSED) {
            ticket.setResolvedAt(Instant.now());
        }
        return ResponseEntity.ok(ApiResponse.ok("Support ticket updated", ticketRepository.save(ticket)));
    }
}
