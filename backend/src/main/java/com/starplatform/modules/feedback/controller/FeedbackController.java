package com.starplatform.modules.feedback.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackSummaryDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.RespondFeedbackRequest;
import com.starplatform.modules.feedback.dto.FeedbackDtos.SubmitFeedbackRequest;
import com.starplatform.modules.feedback.entity.UserFeedback;
import com.starplatform.modules.feedback.service.FeedbackService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/feedback")
@Tag(name = "User Feedback", description = "Direct private feedback from any authenticated user to the Super Admin")
public class FeedbackController {

    private final FeedbackService feedbackService;

    public FeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @PostMapping
    @Operation(summary = "Submit feedback directly to the Super Admin")
    public ResponseEntity<ApiResponse<FeedbackDto>> submitFeedback(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody SubmitFeedbackRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Feedback sent to the Super Admin. Thank you!", feedbackService.submitFeedback(principal, req)));
    }

    @GetMapping("/mine")
    @Operation(summary = "List only the authenticated user's own submitted feedback and Super Admin replies")
    public ResponseEntity<ApiResponse<List<FeedbackDto>>> listMyFeedback(
            @AuthenticationPrincipal StarPrincipal principal
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Your feedback history retrieved", feedbackService.listMyFeedback(principal)));
    }

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Super Admin inbox: list all feedback submitted across all schools and roles")
    public ResponseEntity<ApiResponse<List<FeedbackDto>>> listAllFeedback(
            @RequestParam(required = false) UserFeedback.Status status,
            @RequestParam(required = false) UserFeedback.Category category,
            @RequestParam(required = false) Integer rating,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String search
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Platform feedback inbox retrieved",
                feedbackService.listAllFeedback(status, category, rating, role, search)
        ));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Super Admin feedback analytics summary (counts, average rating, breakdown)")
    public ResponseEntity<ApiResponse<FeedbackSummaryDto>> getSummary() {
        return ResponseEntity.ok(ApiResponse.ok("Feedback summary retrieved", feedbackService.getSummary()));
    }

    @PatchMapping("/{id}/respond")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Super Admin: update feedback status, post reply, and notify the submitter")
    public ResponseEntity<ApiResponse<FeedbackDto>> respond(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody RespondFeedbackRequest req
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Feedback response saved and sender notified",
                feedbackService.respond(principal, id, req)
        ));
    }
}
