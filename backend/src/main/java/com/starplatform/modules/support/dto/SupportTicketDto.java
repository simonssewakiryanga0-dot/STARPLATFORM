package com.starplatform.modules.support.dto;

import com.starplatform.modules.support.entity.SupportTicket;

import java.time.Instant;
import java.util.UUID;

/**
 * Backward-compatible enriched projection of {@link SupportTicket}.
 * Retains every original entity field while adding requester and institution display
 * metadata so Super Admin and School Admin dashboards show who raised each ticket
 * and which school it came from instead of raw UUIDs.
 */
public record SupportTicketDto(
        UUID id,
        String referenceNumber,
        UUID institutionId,
        UUID requesterUserId,
        String requesterName,
        String requesterEmail,
        String institutionName,
        String category,
        String subject,
        String description,
        SupportTicket.Priority priority,
        SupportTicket.Status status,
        UUID assignedOfficer,
        String assignedOfficerName,
        String resolutionNotes,
        Instant createdAt,
        Instant resolvedAt
) {
    public static SupportTicketDto fromEntity(
            SupportTicket ticket,
            String requesterName,
            String requesterEmail,
            String institutionName,
            String assignedOfficerName
    ) {
        return new SupportTicketDto(
                ticket.getId(),
                ticket.getReferenceNumber(),
                ticket.getInstitutionId(),
                ticket.getRequesterUserId(),
                requesterName,
                requesterEmail,
                institutionName,
                ticket.getCategory(),
                ticket.getSubject(),
                ticket.getDescription(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getAssignedOfficer(),
                assignedOfficerName,
                ticket.getResolutionNotes(),
                ticket.getCreatedAt(),
                ticket.getResolvedAt()
        );
    }
}
