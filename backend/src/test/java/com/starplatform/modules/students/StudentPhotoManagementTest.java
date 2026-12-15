package com.starplatform.modules.students;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.infrastructure.storage.LocalFileStorageService;
import com.starplatform.infrastructure.storage.StorageProperties;
import com.starplatform.modules.academic.repository.AcademicUnitRepository;
import com.starplatform.modules.academic.repository.AcademicYearRepository;
import com.starplatform.modules.audit.service.AuditService;
import com.starplatform.modules.institutions.repository.InstitutionRepository;
import com.starplatform.modules.students.dto.StudentDtos.StudentDto;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.EnrollmentRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import com.starplatform.modules.students.service.StudentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StudentPhotoManagementTest {

    @TempDir
    Path tempStorageDir;

    @Mock private StudentRepository studentRepository;
    @Mock private EnrollmentRepository enrollmentRepository;
    @Mock private InstitutionRepository institutionRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private AcademicUnitRepository academicUnitRepository;
    @Mock private AuditService auditService;

    private LocalFileStorageService realStorageService;
    private StudentService studentService;
    private UUID schoolAId;
    private UUID schoolBId;
    private UUID studentId;
    private UUID adminUserId;
    private Student studentA;

    // Minimal valid 16-byte PNG header
    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties();
        props.setLocalPath(tempStorageDir.toString());
        props.setMaxImageBytes(5L * 1024L * 1024L);
        realStorageService = new LocalFileStorageService(props);

        studentService = new StudentService(
                studentRepository,
                enrollmentRepository,
                institutionRepository,
                academicYearRepository,
                academicUnitRepository,
                realStorageService,
                auditService
        );

        schoolAId = UUID.randomUUID();
        schoolBId = UUID.randomUUID();
        studentId = UUID.randomUUID();
        adminUserId = UUID.randomUUID();

        studentA = new Student();
        ReflectionTestUtils.setField(studentA, "id", studentId);
        studentA.setInstitutionId(schoolAId);
        studentA.setAdmissionNumber("KSA-2026-0099");
        studentA.setFirstName("Grace");
        studentA.setLastName("Namukasa");
    }

    @Test
    void uploadsReplacesAndRemovesValidStudentPhotoWithin2MbLimit() {
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolAId)).thenReturn(Optional.of(studentA));
        when(studentRepository.save(any(Student.class))).thenAnswer(inv -> inv.getArgument(0));

        MockMultipartFile firstFile = new MockMultipartFile("file", "grace.png", "image/png", VALID_PNG_BYTES);
        StudentDto uploaded = studentService.uploadPhoto(schoolAId, studentId, firstFile, adminUserId);

        assertThat(uploaded.profileImageKey()).isNotBlank();
        assertThat(uploaded.profileImageKey()).contains("institutions/" + schoolAId + "/students/" + studentId);
        assertThat(studentService.getPhotoStorageKey(schoolAId, studentId)).isEqualTo(uploaded.profileImageKey());
        assertThat(realStorageService.loadAsResource(uploaded.profileImageKey()).exists()).isTrue();

        String firstKey = uploaded.profileImageKey();

        // Replace with a second valid image
        MockMultipartFile secondFile = new MockMultipartFile("file", "grace2.png", "image/png", VALID_PNG_BYTES);
        StudentDto replaced = studentService.uploadPhoto(schoolAId, studentId, secondFile, adminUserId);
        assertThat(replaced.profileImageKey()).isNotEqualTo(firstKey);
        assertThat(realStorageService.loadAsResource(replaced.profileImageKey()).exists()).isTrue();

        // Remove photo
        StudentDto removed = studentService.deletePhoto(schoolAId, studentId, adminUserId);
        assertThat(removed.profileImageKey()).isNull();
        assertThatThrownBy(() -> studentService.getPhotoStorageKey(schoolAId, studentId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsStudentPhotoLargerThan2Mb() {
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolAId)).thenReturn(Optional.of(studentA));

        byte[] oversized = new byte[(int) (StudentService.MAX_STUDENT_PHOTO_BYTES + 1024)];
        System.arraycopy(VALID_PNG_BYTES, 0, oversized, 0, VALID_PNG_BYTES.length);
        MockMultipartFile hugeFile = new MockMultipartFile("file", "huge.png", "image/png", oversized);

        assertThatThrownBy(() -> studentService.uploadPhoto(schoolAId, studentId, hugeFile, adminUserId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("2 MB");
    }

    @Test
    void rejectsNonImageContentDisguisedAsJpg() {
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolAId)).thenReturn(Optional.of(studentA));

        MockMultipartFile fakeImage = new MockMultipartFile(
                "file", "script.jpg", "image/jpeg", "<html>not an image</html>".getBytes());

        assertThatThrownBy(() -> studentService.uploadPhoto(schoolAId, studentId, fakeImage, adminUserId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("not a valid PNG, JPEG, or WebP");
    }

    @Test
    void blocksCrossSchoolStudentPhotoUploadAndLookup() {
        when(studentRepository.findByIdAndInstitutionId(studentId, schoolBId)).thenReturn(Optional.empty());

        MockMultipartFile validFile = new MockMultipartFile("file", "grace.png", "image/png", VALID_PNG_BYTES);

        assertThatThrownBy(() -> studentService.uploadPhoto(schoolBId, studentId, validFile, adminUserId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> studentService.getPhotoStorageKey(schoolBId, studentId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> studentService.deletePhoto(schoolBId, studentId, adminUserId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
