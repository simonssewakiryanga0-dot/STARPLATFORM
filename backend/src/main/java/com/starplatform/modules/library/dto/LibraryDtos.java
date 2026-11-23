package com.starplatform.modules.library.dto;

import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryCategory;
import com.starplatform.modules.library.entity.LibraryResource;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class LibraryDtos {

    private LibraryDtos() {
    }

    public record CreateCategoryRequest(
            @NotBlank @Size(max = 150) String categoryName,
            String description
    ) {
    }

    public record CategoryDto(UUID id, String categoryName, String description) {
        public static CategoryDto from(LibraryCategory c) {
            return new CategoryDto(c.getId(), c.getCategoryName(), c.getDescription());
        }
    }

    public record CreateResourceRequest(
            UUID categoryId,
            @NotBlank @Size(max = 255) String title,
            @Size(max = 200) String author,
            @Size(max = 60) String isbn,
            @Size(max = 150) String publisher,
            Integer publicationYear,
            String description,
            LibraryResource.ResourceType resourceType,
            @Size(max = 100) String shelfLocation,
            @Min(1) Integer totalCopies
    ) {
    }

    public record ResourceDto(
            UUID id, UUID categoryId, String title, String author, String isbn, String publisher,
            Integer publicationYear, String resourceType, String shelfLocation,
            int totalCopies, int availableCopies, String status, Instant uploadedAt
    ) {
        public static ResourceDto from(LibraryResource r) {
            return new ResourceDto(
                    r.getId(), r.getCategoryId(), r.getTitle(), r.getAuthor(), r.getIsbn(),
                    r.getPublisher(), r.getPublicationYear(), r.getResourceType().name(),
                    r.getShelfLocation(), r.getTotalCopies(), r.getAvailableCopies(), r.getStatus(), r.getUploadedAt()
            );
        }
    }

    public record IssueBookRequest(
            @NotNull UUID resourceId,
            @NotNull UUID studentId,
            LocalDate issueDate,
            @NotNull LocalDate dueDate,
            String notes
    ) {
    }

    public record ReturnBookRequest(
            LocalDate returnDate,
            @Size(max = 40) String returnCondition,
            @DecimalMin("0.00") BigDecimal fineAmount,
            String notes
    ) {
    }

    public record BorrowingDto(
            UUID id, UUID resourceId, UUID studentId, LocalDate issueDate, LocalDate dueDate,
            LocalDate returnDate, String returnCondition, BigDecimal fineAmount, String status, String notes
    ) {
        public static BorrowingDto from(BookBorrowing b) {
            return new BorrowingDto(
                    b.getId(), b.getResourceId(), b.getStudentId(), b.getIssueDate(), b.getDueDate(),
                    b.getReturnDate(), b.getReturnCondition(), b.getFineAmount(), b.getStatus().name(), b.getNotes()
            );
        }
    }
}
