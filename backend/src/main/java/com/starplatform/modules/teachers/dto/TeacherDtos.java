package com.starplatform.modules.teachers.dto;

import com.starplatform.modules.teachers.entity.Teacher;
import com.starplatform.modules.teachers.entity.TeachingAssignment;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class TeacherDtos {

    private TeacherDtos() {
    }

    public record RegisterTeacherRequest(
            @Size(max = 80) String staffNumber, // auto-generated if blank
            @NotBlank(message = "First name is required") @Size(max = 100) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 100) String lastName,
            @Size(max = 30) String gender,
            LocalDate dateOfBirth,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 120) String department,
            @Size(max = 150) String qualification,
            @Min(0) Integer experienceYears,
            Teacher.EmploymentType employmentType,
            @Size(max = 150) String specialization,
            String address,
            @Size(max = 100) String homeTown,
            @Size(max = 80) String nationality,
            @Size(max = 150) String nextOfKinName,
            @Size(max = 30) String nextOfKinPhone,
            String bio,
            LocalDate joinedAt
    ) {
    }

    public record UpdateTeacherRequest(
            @Size(max = 100) String firstName,
            @Size(max = 100) String lastName,
            @Email String email,
            @Size(max = 30) String phoneNumber,
            @Size(max = 120) String department,
            @Size(max = 150) String qualification,
            @Min(0) Integer experienceYears,
            Teacher.EmploymentType employmentType,
            @Size(max = 150) String specialization,
            String address,
            String bio
    ) {
    }

    public record ChangeTeacherStatusRequest(
            @NotNull Teacher.EmploymentStatus status
    ) {
    }

    public record TeacherDto(
            UUID id,
            String staffNumber,
            String firstName,
            String lastName,
            String gender,
            LocalDate dateOfBirth,
            String email,
            String phoneNumber,
            String department,
            String qualification,
            Integer experienceYears,
            String employmentType,
            String specialization,
            String employmentStatus,
            String address,
            String homeTown,
            String nationality,
            String nextOfKinName,
            String nextOfKinPhone,
            String bio,
            String profileImageKey,
            LocalDate joinedAt,
            Instant createdAt,
            boolean portalAccountLinked
    ) {
        public TeacherDto(
                UUID id, String staffNumber, String firstName, String lastName, String gender,
                LocalDate dateOfBirth, String email, String phoneNumber, String department,
                String qualification, Integer experienceYears, String employmentType,
                String specialization, String employmentStatus, String address, String homeTown,
                String nationality, String nextOfKinName, String nextOfKinPhone, String bio,
                String profileImageKey, LocalDate joinedAt, Instant createdAt
        ) {
            this(id, staffNumber, firstName, lastName, gender, dateOfBirth, email, phoneNumber, department,
                    qualification, experienceYears, employmentType, specialization, employmentStatus, address,
                    homeTown, nationality, nextOfKinName, nextOfKinPhone, bio, profileImageKey, joinedAt,
                    createdAt, false);
        }

        public static TeacherDto from(Teacher t) {
            return new TeacherDto(
                    t.getId(), t.getStaffNumber(), t.getFirstName(), t.getLastName(), t.getGender(),
                    t.getDateOfBirth(), t.getEmail(), t.getPhoneNumber(), t.getDepartment(),
                    t.getQualification(), t.getExperienceYears(), t.getEmploymentType().name(),
                    t.getSpecialization(), t.getEmploymentStatus().name(), t.getAddress(),
                    t.getHomeTown(), t.getNationality(), t.getNextOfKinName(), t.getNextOfKinPhone(),
                    t.getBio(), t.getProfileImageKey(), t.getJoinedAt(), t.getCreatedAt(),
                    t.getUserId() != null
            );
        }
    }

    public record CreateTeachingAssignmentRequest(
            @NotNull UUID teacherId,
            @NotNull UUID academicUnitId,
            @NotNull UUID subjectId,
            @NotNull UUID academicYearId,
            UUID academicPeriodId
    ) {
    }

    public record TeachingAssignmentDto(
            UUID id,
            UUID teacherId,
            UUID academicUnitId,
            UUID subjectId,
            UUID academicYearId,
            UUID academicPeriodId,
            String status,
            Instant createdAt
    ) {
        public static TeachingAssignmentDto from(TeachingAssignment ta) {
            return new TeachingAssignmentDto(
                    ta.getId(), ta.getTeacherId(), ta.getAcademicUnitId(), ta.getSubjectId(),
                    ta.getAcademicYearId(), ta.getAcademicPeriodId(), ta.getStatus().name(), ta.getCreatedAt()
            );
        }
    }
}
