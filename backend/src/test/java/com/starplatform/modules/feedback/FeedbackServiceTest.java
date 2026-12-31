package com.starplatform.modules.feedback;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.feedback.controller.FeedbackController;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.FeedbackSummaryDto;
import com.starplatform.modules.feedback.dto.FeedbackDtos.RespondFeedbackRequest;
import com.starplatform.modules.feedback.dto.FeedbackDtos.SubmitFeedbackRequest;
import com.starplatform.modules.feedback.entity.UserFeedback;
import com.starplatform.modules.feedback.repository.UserFeedbackRepository;
import com.starplatform.modules.feedback.service.FeedbackService;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.repository.NotificationRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FeedbackServiceTest {

    @Mock private UserFeedbackRepository feedbackRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private NotificationRepository notificationRepository;

    private FeedbackService feedbackService;

    @BeforeEach
    void setUp() {
        feedbackService = new FeedbackService(feedbackRepository, institutionRepository, notificationRepository);
    }

    @Test
    void serviceMethodsDeclareTransactionalBoundariesForRls() throws Exception {
        Method submit = FeedbackService.class.getMethod("submitFeedback", StarPrincipal.class, SubmitFeedbackRequest.class);
        Method mine = FeedbackService.class.getMethod("listMyFeedback", StarPrincipal.class);
        Method all = FeedbackService.class.getMethod(
                "listAllFeedback",
                UserFeedback.Status.class,
                UserFeedback.Category.class,
                Integer.class,
                String.class,
                String.class
        );
        Method summary = FeedbackService.class.getMethod("getSummary");
        Method respond = FeedbackService.class.getMethod("respond", StarPrincipal.class, UUID.class, RespondFeedbackRequest.class);

        assertNotNull(submit.getAnnotation(Transactional.class));
        assertTrue(mine.getAnnotation(Transactional.class).readOnly());
        assertTrue(all.getAnnotation(Transactional.class).readOnly());
        assertTrue(summary.getAnnotation(Transactional.class).readOnly());
        assertNotNull(respond.getAnnotation(Transactional.class));
    }

    @Test
    void superAdminEndpointsRequireSuperAdminRole() throws Exception {
        Method listAll = FeedbackController.class.getMethod(
                "listAllFeedback",
                UserFeedback.Status.class,
                UserFeedback.Category.class,
                Integer.class,
                String.class,
                String.class
        );
        Method getSummary = FeedbackController.class.getMethod("getSummary");
        Method respond = FeedbackController.class.getMethod(
                "respond", StarPrincipal.class, UUID.class, RespondFeedbackRequest.class
        );

        assertEquals("hasRole('SUPER_ADMIN')", listAll.getAnnotation(PreAuthorize.class).value());
        assertEquals("hasRole('SUPER_ADMIN')", getSummary.getAnnotation(PreAuthorize.class).value());
        assertEquals("hasRole('SUPER_ADMIN')", respond.getAnnotation(PreAuthorize.class).value());
    }

    @Test
    void submitFeedbackSnapshotsSenderIdentityAndSchool() {
        UUID instId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        StarPrincipal teacher = new StarPrincipal(
                userId, "teacher@school.ug", "Grace", "Namono",
                instId, false, List.of("TEACHER"), List.of(), UUID.randomUUID()
        );
        Institution inst = new Institution();
        inst.setInstitutionName("Kampala Star Academy");

        when(institutionRepository.findById(instId)).thenReturn(Optional.of(inst));
        when(feedbackRepository.save(any(UserFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        FeedbackDto dto = feedbackService.submitFeedback(teacher, new SubmitFeedbackRequest(
                UserFeedback.Category.FEATURE_REQUEST,
                5,
                "  Add dark mode  ",
                "  Dark mode would help teachers grading at night.  ",
                UserFeedback.SourceClient.MOBILE,
                "TeacherPortal / Marks"
        ));

        assertTrue(dto.referenceNumber().startsWith("FB-"));
        assertEquals(userId, dto.userId());
        assertEquals(instId, dto.institutionId());
        assertEquals("Grace Namono", dto.senderName());
        assertEquals("teacher@school.ug", dto.senderEmail());
        assertEquals("TEACHER", dto.senderRole());
        assertEquals("Kampala Star Academy", dto.institutionName());
        assertEquals(5, dto.rating());
        assertEquals("Add dark mode", dto.subject());
        assertEquals("Dark mode would help teachers grading at night.", dto.message());
        assertEquals(UserFeedback.SourceClient.MOBILE, dto.sourceClient());
        assertEquals("TeacherPortal / Marks", dto.pageUrlOrScreen());
        assertEquals(UserFeedback.Status.NEW, dto.status());
    }

    @Test
    void submitFeedbackRejectsBlankFieldsAndOutOfRangeRating() {
        StarPrincipal student = new StarPrincipal(
                UUID.randomUUID(), "stu@school.ug", "John", "Okello",
                UUID.randomUUID(), false, List.of("STUDENT"), List.of(), UUID.randomUUID()
        );

        assertThrows(BusinessValidationException.class, () -> feedbackService.submitFeedback(
                student, new SubmitFeedbackRequest(UserFeedback.Category.BUG, 3, "   ", "Valid msg", null, null)
        ));
        assertThrows(BusinessValidationException.class, () -> feedbackService.submitFeedback(
                student, new SubmitFeedbackRequest(UserFeedback.Category.BUG, 3, "Valid subj", "   ", null, null)
        ));
        assertThrows(BusinessValidationException.class, () -> feedbackService.submitFeedback(
                student, new SubmitFeedbackRequest(UserFeedback.Category.BUG, 6, "Valid subj", "Valid msg", null, null)
        ));
    }

    @Test
    void getSummaryComputesCountsAndAverageRating() {
        UserFeedback f1 = buildFeedback("NEW", 5);
        UserFeedback f2 = buildFeedback("PLANNED", 4);
        UserFeedback f3 = buildFeedback("RESOLVED", null);

        when(feedbackRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(f1, f2, f3));

        FeedbackSummaryDto summary = feedbackService.getSummary();
        assertEquals(3, summary.total());
        assertEquals(1, summary.newCount());
        assertEquals(1, summary.plannedCount());
        assertEquals(1, summary.resolvedCount());
        assertEquals(2, summary.ratedCount());
        assertEquals(4.5, summary.averageRating());
        assertEquals(1L, summary.ratingBreakdown().get(5));
        assertEquals(1L, summary.ratingBreakdown().get(4));
        assertEquals(0L, summary.ratingBreakdown().get(1));
    }

    @Test
    void respondUpdatesFeedbackAndNotifiesOriginalSender() {
        UUID feedbackId = UUID.randomUUID();
        UUID senderId = UUID.randomUUID();
        UUID instId = UUID.randomUUID();
        UUID superAdminId = UUID.randomUUID();

        UserFeedback existing = buildFeedback("NEW", 4);
        existing.setUserId(senderId);
        existing.setInstitutionId(instId);
        existing.setReferenceNumber("FB-2026-ABCDEF");
        existing.setSubject("Faster CSV export");

        StarPrincipal superAdmin = new StarPrincipal(
                superAdminId, "super@star.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"), List.of(), UUID.randomUUID()
        );

        when(feedbackRepository.findById(feedbackId)).thenReturn(Optional.of(existing));
        when(feedbackRepository.save(any(UserFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        FeedbackDto updated = feedbackService.respond(
                superAdmin, feedbackId,
                new RespondFeedbackRequest(UserFeedback.Status.PLANNED, "Scheduled for our next release!")
        );

        assertEquals(UserFeedback.Status.PLANNED, updated.status());
        assertEquals("Scheduled for our next release!", updated.superAdminReply());
        assertEquals(superAdminId, updated.respondedBy());
        assertNotNull(updated.respondedAt());

        ArgumentCaptor<Notification> noticeCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(noticeCaptor.capture());
        Notification notice = noticeCaptor.getValue();
        assertEquals(senderId, notice.getUserId());
        assertEquals(instId, notice.getInstitutionId());
        assertEquals("USER", notice.getTargetAudience());
        assertEquals("FEEDBACK_REPLY", notice.getNotificationType());
        assertTrue(notice.getTitle().contains("FB-2026-ABCDEF"));
        assertTrue(notice.getMessage().contains("Scheduled for our next release!"));
    }

    @Test
    void respondThrowsWhenFeedbackMissing() {
        UUID missingId = UUID.randomUUID();
        StarPrincipal superAdmin = new StarPrincipal(
                UUID.randomUUID(), "super@star.ug", "Simon", "Ssewakiryanga",
                null, true, List.of("SUPER_ADMIN"), List.of(), UUID.randomUUID()
        );
        when(feedbackRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> feedbackService.respond(
                superAdmin, missingId, new RespondFeedbackRequest(UserFeedback.Status.REVIEWED, "Noted")
        ));
    }

    private UserFeedback buildFeedback(String status, Integer rating) {
        UserFeedback f = new UserFeedback();
        f.setReferenceNumber("FB-2026-TEST01");
        f.setUserId(UUID.randomUUID());
        f.setSenderName("Test User");
        f.setSenderRole("SCHOOL_ADMIN");
        f.setCategory(UserFeedback.Category.SUGGESTION);
        f.setRating(rating != null ? rating.shortValue() : null);
        f.setSubject("Sample");
        f.setMessage("Sample message");
        f.setSourceClient(UserFeedback.SourceClient.WEB);
        f.setStatus(UserFeedback.Status.valueOf(status));
        return f;
    }
}
