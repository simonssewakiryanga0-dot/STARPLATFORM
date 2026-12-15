package com.starplatform.modules.students.dto;

import com.starplatform.modules.students.entity.Enrollment;
import com.starplatform.modules.students.entity.Student;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class StudentDtos {

    private StudentDtos() {
    }

    public record RegisterStudentRequest(
            @Size(max = 80) String admissionNumber, // auto-generated if blank
            @NotBlank(message = "First name is required") @Size(max = 100) String firstName,
            @Size(max = 100) String middleName,
            @NotBlank(message = "Last name is required") @Size(max = 100) String lastName,
            LocalDate dateOfBirth,
            @Size(max = 30) String gender,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            String address,
            @Size(max = 150) String guardianName,
            @Size(max = 30) String guardianPhone,
            @Email String guardianEmail,
            LocalDate admissionDate,
            String notes,
            // Optional immediate enrollment into a class & academic year
            UUID academicYearId,
            UUID academicUnitId,
            @Size(max = 40) String rollNumber
    ) {
    }

    public record UpdateStudentRequest(
            @Size(max = 100) String firstName,
            @Size(max = 100) String middleName,
            @Size(max = 100) String lastName,
            LocalDate dateOfBirth,
            @Size(max = 30) String gender,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            String address,
            @Size(max = 150) String guardianName,
            @Size(max = 30) String guardianPhone,
            @Email String guardianEmail,
            String notes
    ) {
    }

    public record ChangeStudentStatusRequest(
            @NotNull Student.Status status
    ) {
    }

    public record StudentDto(
            UUID id,
            String admissionNumber,
            String firstName,
            String middleName,
            String lastName,
            LocalDate dateOfBirth,
            String gender,
            String email,
            String phoneNumber,
            String address,
            String guardianName,
            String guardianPhone,
            String guardianEmail,
            String profileImageKey,
            LocalDate admissionDate,
            String status,
            String notes,
            Instant createdAt,
            boolean portalAccountLinked
    ) {
        public StudentDto(
                UUID id, String admissionNumber, String firstName, String middleName, String lastName,
                LocalDate dateOfBirth, String gender, String email, String phoneNumber, String address,
                String guardianName, String guardianPhone, String guardianEmail, String profileImageKey,
                LocalDate admissionDate, String status, String notes, Instant createdAt
        ) {
            this(id, admissionNumber, firstName, middleName, lastName, dateOfBirth, gender, email, phoneNumber,
                    address, guardianName, guardianPhone, guardianEmail, profileImageKey, admissionDate, status,
                    notes, createdAt, false);
        }

        public static StudentDto from(Student s) {
            return new StudentDto(
                    s.getId(), s.getAdmissionNumber(), s.getFirstName(), s.getMiddleName(), s.getLastName(),
                    s.getDateOfBirth(), s.getGender(), s.getEmail(), s.getPhoneNumber(), s.getAddress(),
                    s.getGuardianName(), s.getGuardianPhone(), s.getGuardianEmail(), s.getProfileImageKey(),
                    s.getAdmissionDate(), s.getStatus().name(), s.getNotes(), s.getCreatedAt(),
                    s.getUserId() != null
            );
        }
    }

    public record CreateEnrollmentRequest(
            @NotNull UUID studentId,
            @NotNull UUID academicYearId,
            @NotNull UUID academicUnitId,
            @Size(max = 40) String rollNumber,
            LocalDate enrollmentDate
    ) {
    }

    public record EnrollmentDto(
            UUID id,
            UUID studentId,
            UUID academicYearId,
            UUID academicUnitId,
            String rollNumber,
            LocalDate enrollmentDate,
            String enrollmentStatus
    ) {
        public static EnrollmentDto from(Enrollment e) {
            return new EnrollmentDto(
                    e.getId(), e.getStudentId(), e.getAcademicYearId(), e.getAcademicUnitId(),
                    e.getRollNumber(), e.getEnrollmentDate(), e.getEnrollmentStatus().name()
            );
        }
    }
}
