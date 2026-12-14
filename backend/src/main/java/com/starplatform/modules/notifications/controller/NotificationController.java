package com.starplatform.modules.notifications.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.service.NotificationService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications & Announcements", description = "School announcements and personal notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public record CreateAnnouncementRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank String message,
            String targetAudience,
            String notificationType,
            String priority
    ) {
    }

    @GetMapping
    @Operation(summary = "List announcements and notifications for the active institution")
    public ResponseEntity<ApiResponse<List<Notification>>> list(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok(
                "Notifications retrieved",
                notificationService.listByInstitution(institutionId)
        ));
    }

    @GetMapping("/unread")
    @Operation(summary = "List unread personal notifications")
    public ResponseEntity<ApiResponse<List<Notification>>> unread(@AuthenticationPrincipal StarPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Unread notifications retrieved",
                notificationService.listUnreadForUser(principal.userId())
        ));
    }

    @PostMapping("/announcements")
    @PreAuthorize("hasAuthority('notification.send')")
    @Operation(summary = "Compose and broadcast a school announcement")
    public ResponseEntity<ApiResponse<Notification>> sendAnnouncement(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateAnnouncementRequest req
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(
                        "Announcement sent successfully",
                        notificationService.sendAnnouncement(institutionId, principal.userId(), req)
                ));
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark personal notification as read")
    public ResponseEntity<ApiResponse<Notification>> markAsRead(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Notification marked as read",
                notificationService.markAsRead(principal.userId(), id)
        ));
    }
}
