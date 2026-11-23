package com.starplatform.modules.attendance;

import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.attendance.dto.AttendanceDtos.AttendanceSummaryDto;
import com.starplatform.modules.attendance.dto.AttendanceDtos.StudentAttendanceEntry;
import com.starplatform.modules.attendance.dto.AttendanceDtos.SubmitAttendanceBatchRequest;
import com.starplatform.modules.attendance.entity.AttendanceRecord;
import com.starplatform.modules.attendance.entity.AttendanceSession;
import com.starplatform.modules.attendance.repository.AttendanceRecordRepository;
import com.starplatform.modules.attendance.repository.AttendanceSessionRepository;
import com.starplatform.modules.attendance.service.AttendanceService;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    @Mock private AttendanceSessionRepository sessionRepository;
    @Mock private AttendanceRecordRepository recordRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private StudentRepository studentRepository;

    private AttendanceService attendanceService;

    @BeforeEach
    void setUp() {
        attendanceService = new AttendanceService(sessionRepository, recordRepository, academicUnitRepository, studentRepository);
    }

    @Test
    void calculatesAttendancePercentageAccurately() {
        assertThat(AttendanceService.calculatePercentage(6, 8)).isEqualByComparingTo(new BigDecimal("75.0"));
        assertThat(AttendanceService.calculatePercentage(0, 0)).isEqualByComparingTo(new BigDecimal("0.0"));
    }

    @Test
    void submitRecordsUpsertsWithoutDuplicatingAndReturnsSummary() {
        UUID instId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();

        AttendanceSession session = new AttendanceSession();
        when(sessionRepository.findByIdAndInstitutionId(sessionId, instId)).thenReturn(Optional.of(session));
        when(studentRepository.findByIdAndInstitutionId(any(), any())).thenReturn(Optional.of(new Student()));
        when(recordRepository.findByAttendanceSessionIdAndStudentId(any(), any())).thenReturn(Optional.empty());
        when(recordRepository.save(any(AttendanceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        AttendanceRecord r1 = new AttendanceRecord();
        r1.setStudentId(s1);
        r1.setAttendanceStatus(AttendanceRecord.AttendanceStatus.PRESENT);
        AttendanceRecord r2 = new AttendanceRecord();
        r2.setStudentId(s2);
        r2.setAttendanceStatus(AttendanceRecord.AttendanceStatus.ABSENT);
        when(recordRepository.findAllByInstitutionIdAndAttendanceSessionId(instId, sessionId))
                .thenReturn(List.of(r1, r2));

        SubmitAttendanceBatchRequest req = new SubmitAttendanceBatchRequest(
                List.of(
                        new StudentAttendanceEntry(s1, AttendanceRecord.AttendanceStatus.PRESENT, "On time"),
                        new StudentAttendanceEntry(s2, AttendanceRecord.AttendanceStatus.ABSENT, "Sick")
                ),
                true
        );

        AttendanceSummaryDto summary = attendanceService.submitRecords(instId, sessionId, req, UUID.randomUUID());
        assertThat(summary.totalStudents()).isEqualTo(2);
        assertThat(summary.presentCount()).isEqualTo(1);
        assertThat(summary.absentCount()).isEqualTo(1);
        assertThat(summary.attendancePercentage()).isEqualByComparingTo(new BigDecimal("50.0"));
    }
}
