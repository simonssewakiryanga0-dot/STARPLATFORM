package com.starplatform.modules.support.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.support.dto.SupportTicketDto;
import com.starplatform.modules.support.entity.SupportTicket;
import com.starplatform.modules.support.service.SupportTicketService;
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

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/support/tickets")
@Tag(name = "Help & Support", description = "Support ticket submission and Super Admin resolution")
public class SupportTicketController {

    private final SupportTicketService ticketService;

    public SupportTicketController(SupportTicketService ticketService) {
        this.ticketService = ticketService;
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
    public ResponseEntity<ApiResponse<SupportTicketDto>> createTicket(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateTicketRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Support ticket submitted", ticketService.createTicket(principal, req)));
    }

    @GetMapping
    @Operation(summary = "List authorized support tickets (Super Admin sees all; schools see own school only)")
    public ResponseEntity<ApiResponse<List<SupportTicketDto>>> listTickets(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Support tickets retrieved", ticketService.listTickets(principal)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('support.manage')")
    @Operation(summary = "Update support ticket status, resolution notes, and notify requester")
    public ResponseEntity<ApiResponse<SupportTicketDto>> updateStatus(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTicketStatusRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Support ticket updated",
                ticketService.updateStatus(principal.userId(), id, req)
        ));
    }
}
