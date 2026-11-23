package com.starplatform.modules.library.service;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.common.exception.ResourceNotFoundException;
import com.starplatform.modules.library.dto.LibraryDtos.BorrowingDto;
import com.starplatform.modules.library.dto.LibraryDtos.CategoryDto;
import com.starplatform.modules.library.dto.LibraryDtos.CreateCategoryRequest;
import com.starplatform.modules.library.dto.LibraryDtos.CreateResourceRequest;
import com.starplatform.modules.library.dto.LibraryDtos.IssueBookRequest;
import com.starplatform.modules.library.dto.LibraryDtos.ResourceDto;
import com.starplatform.modules.library.dto.LibraryDtos.ReturnBookRequest;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryCategory;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryCategoryRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.students.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class LibraryService {

    private static final BigDecimal DEFAULT_DAILY_OVERDUE_FINE_UGX = new BigDecimal("1000.00");

    private final LibraryCategoryRepository categoryRepository;
    private final LibraryResourceRepository resourceRepository;
    private final BookBorrowingRepository borrowingRepository;
    private final StudentRepository studentRepository;

    public LibraryService(
            LibraryCategoryRepository categoryRepository,
            LibraryResourceRepository resourceRepository,
            BookBorrowingRepository borrowingRepository,
            StudentRepository studentRepository
    ) {
        this.categoryRepository = categoryRepository;
        this.resourceRepository = resourceRepository;
        this.borrowingRepository = borrowingRepository;
        this.studentRepository = studentRepository;
    }

    @Transactional(readOnly = true)
    public List<CategoryDto> listCategories(UUID institutionId) {
        return categoryRepository.findAllByInstitutionIdOrderByCategoryNameAsc(institutionId)
                .stream().map(CategoryDto::from).toList();
    }

    @Transactional
    public CategoryDto createCategory(UUID institutionId, CreateCategoryRequest req) {
        LibraryCategory cat = new LibraryCategory();
        cat.setInstitutionId(institutionId);
        cat.setCategoryName(req.categoryName().trim());
        cat.setDescription(req.description());
        return CategoryDto.from(categoryRepository.save(cat));
    }

    @Transactional(readOnly = true)
    public List<ResourceDto> listResources(UUID institutionId) {
        return resourceRepository.findAllByInstitutionIdAndStatusOrderByUploadedAtDesc(institutionId, "ACTIVE")
                .stream().map(ResourceDto::from).toList();
    }

    @Transactional
    public ResourceDto addResource(UUID institutionId, CreateResourceRequest req, UUID actorUserId) {
        int copies = req.totalCopies() != null ? req.totalCopies() : 1;
        LibraryResource res = new LibraryResource();
        res.setInstitutionId(institutionId);
        res.setCategoryId(req.categoryId());
        res.setTitle(req.title().trim());
        res.setAuthor(req.author());
        res.setIsbn(req.isbn());
        res.setPublisher(req.publisher());
        res.setPublicationYear(req.publicationYear());
        res.setDescription(req.description());
        res.setResourceType(req.resourceType() != null ? req.resourceType() : LibraryResource.ResourceType.PHYSICAL_BOOK);
        res.setShelfLocation(req.shelfLocation());
        res.setTotalCopies(copies);
        res.setAvailableCopies(copies);
        res.setUploadedBy(actorUserId);
        return ResourceDto.from(resourceRepository.save(res));
    }

    @Transactional
    public BorrowingDto issueBook(UUID institutionId, IssueBookRequest req, UUID actorUserId) {
        LibraryResource resource = resourceRepository.findByIdAndInstitutionId(req.resourceId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("LIBRARY_RESOURCE_NOT_FOUND", "Library book not found"));
        studentRepository.findByIdAndInstitutionId(req.studentId(), institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("STUDENT_NOT_FOUND", "Student not found in this school"));

        if (resource.getAvailableCopies() <= 0) {
            throw new BusinessValidationException("NO_COPIES_AVAILABLE", "All copies of this book are currently borrowed");
        }

        LocalDate issueDate = req.issueDate() != null ? req.issueDate() : LocalDate.now();
        if (req.dueDate().isBefore(issueDate)) {
            throw new BusinessValidationException("INVALID_DUE_DATE", "Due date cannot be before issue date");
        }

        resource.setAvailableCopies(resource.getAvailableCopies() - 1);
        resourceRepository.save(resource);

        BookBorrowing borrowing = new BookBorrowing();
        borrowing.setInstitutionId(institutionId);
        borrowing.setResourceId(resource.getId());
        borrowing.setStudentId(req.studentId());
        borrowing.setIssueDate(issueDate);
        borrowing.setDueDate(req.dueDate());
        borrowing.setStatus(BookBorrowing.Status.ISSUED);
        borrowing.setNotes(req.notes());
        borrowing.setIssuedBy(actorUserId);
        return BorrowingDto.from(borrowingRepository.save(borrowing));
    }

    @Transactional
    public BorrowingDto returnBook(UUID institutionId, UUID borrowingId, ReturnBookRequest req) {
        BookBorrowing borrowing = borrowingRepository.findByIdAndInstitutionId(borrowingId, institutionId)
                .orElseThrow(() -> new ResourceNotFoundException("BORROWING_NOT_FOUND", "Borrowing record not found"));

        if (borrowing.getStatus() == BookBorrowing.Status.RETURNED) {
            throw new BusinessValidationException("ALREADY_RETURNED", "This book has already been returned");
        }

        LocalDate returnDate = (req != null && req.returnDate() != null) ? req.returnDate() : LocalDate.now();
        long overdueDays = Math.max(0, ChronoUnit.DAYS.between(borrowing.getDueDate(), returnDate));
        BigDecimal computedFine = (req != null && req.fineAmount() != null)
                ? req.fineAmount()
                : DEFAULT_DAILY_OVERDUE_FINE_UGX.multiply(BigDecimal.valueOf(overdueDays));

        borrowing.setReturnDate(returnDate);
        borrowing.setReturnCondition(req != null && req.returnCondition() != null ? req.returnCondition() : "Good");
        borrowing.setFineAmount(computedFine);
        borrowing.setStatus(BookBorrowing.Status.RETURNED);
        if (req != null && req.notes() != null) {
            borrowing.setNotes(req.notes());
        }

        LibraryResource resource = resourceRepository.findByIdAndInstitutionId(borrowing.getResourceId(), institutionId)
                .orElse(null);
        if (resource != null && resource.getAvailableCopies() < resource.getTotalCopies()) {
            resource.setAvailableCopies(resource.getAvailableCopies() + 1);
            resourceRepository.save(resource);
        }

        return BorrowingDto.from(borrowingRepository.save(borrowing));
    }

    @Transactional(readOnly = true)
    public List<BorrowingDto> listBorrowings(UUID institutionId) {
        return borrowingRepository.findAllByInstitutionIdOrderByIssueDateDescCreatedAtDesc(institutionId)
                .stream().map(BorrowingDto::from).toList();
    }
}
