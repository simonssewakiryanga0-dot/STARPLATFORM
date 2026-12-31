package com.starplatform.modules.notifications;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.institutions.entity.Institution;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.notifications.controller.NotificationController.CreateAnnouncementRequest;
import com.starplatform.modules.notifications.entity.Notification;
import com.starplatform.modules.notifications.repository.NotificationRepository;
import com.starplatform.modules.notifications.service.NotificationService;
import com.starplatform.modules.support.controller.SupportTicketController.CreateTicketRequest;
import com.starplatform.modules.support.controller.SupportTicketController.UpdateTicketStatusRequest;
import com.starplatform.modules.support.dto.SupportTicketDto;
import com.starplatform.modules.support.entity.SupportTicket;
import com.starplatform.modules.support.repository.SupportTicketRepository;
import com.starplatform.modules.support.service.SupportTicketService;
import com.starplatform.modules.users.entity.User;
import com.starplatform.modules.users.repository.UserRepository;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationAndSupportServiceTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private SupportTicketRepository ticketRepository;
    @Mock private UserRepository userRepository;
    @Mock private InstitutionRepository institutionRepository;

    private NotificationService notificationService;
    private SupportTicketService supportTicketService;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationService(notificationRepository);
        supportTicketService = new SupportTicketService(
                ticketRepository,
                userRepository,
                institutionRepository,
                notificationRepository
        );
    }

    @Test
    void notificationAndSupportServicesDeclareTransactionalBoundariesForRls() throws Exception {
        Method listNoti = NotificationService.class.getMethod("listByInstitution", UUID.class);
        Method unreadNoti = NotificationService.class.getMethod("listUnreadForUser", UUID.class);
        Method sendNoti = NotificationService.class.getMethod("sendAnnouncement", UUID.class, UUID.class, CreateAnnouncementRequest.class);
        Method readNoti = NotificationService.class.getMethod("markAsRead", UUID.class, UUID.class);

        assertTrue(listNoti.getAnnotation(Transactional.class).readOnly());
        assertTrue(unreadNoti.getAnnotation(Transactional.class).readOnly());
        assertNotNull(sendNoti.getAnnotation(Transactional.class));
        assertNotNull(readNoti.getAnnotation(Transactional.class));

        Method createTkt = SupportTicketService.class.getMethod("createTicket", StarPrincipal.class, CreateTicketRequest.class);
        Method listTkt = SupportTicketService.class.getMethod("listTickets", StarPrincipal.class);
        Method updateTkt = SupportTicketService.class.getMethod("updateStatus", UUID.class, UUID.class, UpdateTicketStatusRequest.class);

        assertNotNull(createTkt.getAnnotation(Transactional.class));
        assertTrue(listTkt.getAnnotation(Transactional.class).readOnly());
        assertNotNull(updateTkt.getAnnotation(Transactional.class));
    }

    @Test
    void sendAnnouncementNormalizesAndValidatesFields() {
        UUID instId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        Notification saved = notificationService.sendAnnouncement(
                instId,
                userId,
                new CreateAnnouncementRequest("  Term 1 Notice  ", "  Assembly at 8 AM  ", "students", "academic", "high")
        );

        assertEquals(instId, saved.getInstitutionId());
        assertEquals(userId, saved.getCreatedBy());
        assertEquals("Term 1 Notice", saved.getTitle());
        assertEquals("STUDENTS", saved.getTargetAudience());
        assertEquals("ACADEMIC", saved.getNotificationType());
        assertEquals("HIGH", saved.getPriority());

        assertThrows(BusinessValidationException.class, () -> notificationService.sendAnnouncement(
                instId, userId, new CreateAnnouncementRequest("Bad", "Msg", "EVERYONE", "GENERAL", "NORMAL")
        ));
        assertThrows(BusinessValidationException.class, () -> notificationService.sendAnnouncement(
                instId, userId, new CreateAnnouncementRequest("Bad", "Msg", "ALL_SCHOOL", "GENERAL", "CRITICAL")
        ));
    }

    @Test
    void markAsReadRejectsUnownedNotification() {
        UUID userId = UUID.randomUUID();
        UUID notiId = UUID.randomUUID();
        when(notificationRepository.findByIdAndUserId(notiId, userId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> notificationService.markAsRead(userId, notiId));
    }

    @Test
    void createTicketGeneratesUniqueReferencesEnrichesMetadataAndScopesToPrincipalSchool() {
        UUID instA = UUID.randomUUID();
        UUID instB = UUID.randomUUID();
        StarPrincipal schoolA = new StarPrincipal(UUID.randomUUID(), "a@school.ug", "Admin", "A", instA, false, List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID());
        StarPrincipal schoolB = new StarPrincipal(UUID.randomUUID(), "b@school.ug", "Admin", "B", instB, false, List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID());
        Institution institutionA = new Institution();
        institutionA.setInstitutionName("Alpha Junior School");

        when(ticketRepository.save(any(SupportTicket.class))).thenAnswer(inv -> inv.getArgument(0));
        when(institutionRepository.findById(instA)).thenReturn(Optional.of(institutionA));
        when(institutionRepository.findById(instB)).thenReturn(Optional.empty());

        SupportTicketDto t1 = supportTicketService.createTicket(
                schoolA, new CreateTicketRequest("Technical Issue", "Subject A", "Desc A", SupportTicket.Priority.HIGH)
        );
        SupportTicketDto t2 = supportTicketService.createTicket(
                schoolB, new CreateTicketRequest("Account Access", "Subject B", "Desc B", null)
        );

        assertTrue(t1.referenceNumber().startsWith("SP-"));
        assertTrue(t2.referenceNumber().startsWith("SP-"));
        assertNotEquals(t1.referenceNumber(), t2.referenceNumber());
        assertEquals(instA, t1.institutionId());
        assertEquals("Admin A", t1.requesterName());
        assertEquals("a@school.ug", t1.requesterEmail());
        assertEquals("Alpha Junior School", t1.institutionName());
        assertEquals(SupportTicket.Status.OPEN, t1.status());
        assertEquals(SupportTicket.Priority.NORMAL, t2.priority());
    }

    @Test
    void listTicketsRoutesByRoleAndUpdateStatusEnrichesAndNotifiesRequester() {
        UUID instId = UUID.randomUUID();
        UUID requesterId = UUID.randomUUID();
        UUID officerId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        StarPrincipal schoolAdmin = new StarPrincipal(requesterId, "admin@school.ug", "School", "Admin", instId, false, List.of("SCHOOL_ADMIN"), List.of(), UUID.randomUUID());
        StarPrincipal superAdmin = new StarPrincipal(officerId, "super@star.ug", "Super", "Admin", null, true, List.of("SUPER_ADMIN"), List.of(), UUID.randomUUID());

        when(ticketRepository.findAllByInstitutionIdOrderByCreatedAtDesc(instId)).thenReturn(List.of());
        when(ticketRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());
        supportTicketService.listTickets(schoolAdmin);
        supportTicketService.listTickets(superAdmin);
        verify(ticketRepository).findAllByInstitutionIdOrderByCreatedAtDesc(instId);
        verify(ticketRepository).findAllByOrderByCreatedAtDesc();

        SupportTicket ticket = new SupportTicket();
        ticket.setReferenceNumber("SP-2026-ABCDEF");
        ticket.setInstitutionId(instId);
        ticket.setRequesterUserId(requesterId);
        ticket.setSubject("Cannot print report cards");
        ticket.setPriority(SupportTicket.Priority.HIGH);

        User requester = new User();
        ReflectionTestUtils.setField(requester, "id", requesterId);
        requester.setFirstName("Grace");
        requester.setLastName("Namono");
        requester.setEmail("grace@school.ug");

        User officer = new User();
        ReflectionTestUtils.setField(officer, "id", officerId);
        officer.setFirstName("Simon");
        officer.setLastName("Ssewakiryanga");
        officer.setEmail("super@star.ug");

        Institution inst = new Institution();
        ReflectionTestUtils.setField(inst, "id", instId);
        inst.setInstitutionName("Kampala Star Academy");

        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(SupportTicket.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findAllById(any())).thenReturn(List.of(requester, officer));
        when(institutionRepository.findAllById(any())).thenReturn(List.of(inst));

        SupportTicketDto resolved = supportTicketService.updateStatus(
                officerId, ticketId, new UpdateTicketStatusRequest(SupportTicket.Status.RESOLVED, "Fixed in v1.1")
        );
        assertEquals(SupportTicket.Status.RESOLVED, resolved.status());
        assertEquals("Fixed in v1.1", resolved.resolutionNotes());
        assertEquals(officerId, resolved.assignedOfficer());
        assertEquals("Simon Ssewakiryanga", resolved.assignedOfficerName());
        assertEquals("Grace Namono", resolved.requesterName());
        assertEquals("grace@school.ug", resolved.requesterEmail());
        assertEquals("Kampala Star Academy", resolved.institutionName());
        assertNotNull(resolved.resolvedAt());

        ArgumentCaptor<Notification> noticeCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(noticeCaptor.capture());
        Notification notice = noticeCaptor.getValue();
        assertEquals(requesterId, notice.getUserId());
        assertEquals(instId, notice.getInstitutionId());
        assertEquals("SUPPORT_UPDATE", notice.getNotificationType());
        assertTrue(notice.getTitle().contains("SP-2026-ABCDEF"));
        assertTrue(notice.getMessage().contains("Fixed in v1.1"));
    }
}
