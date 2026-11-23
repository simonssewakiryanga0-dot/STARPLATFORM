package com.starplatform.modules.library;

import com.starplatform.common.exception.BusinessValidationException;
import com.starplatform.modules.library.dto.LibraryDtos.BorrowingDto;
import com.starplatform.modules.library.dto.LibraryDtos.IssueBookRequest;
import com.starplatform.modules.library.dto.LibraryDtos.ReturnBookRequest;
import com.starplatform.modules.library.entity.BookBorrowing;
import com.starplatform.modules.library.entity.LibraryResource;
import com.starplatform.modules.library.repository.BookBorrowingRepository;
import com.starplatform.modules.library.repository.LibraryCategoryRepository;
import com.starplatform.modules.library.repository.LibraryResourceRepository;
import com.starplatform.modules.library.service.LibraryService;
import com.starplatform.modules.students.entity.Student;
import com.starplatform.modules.students.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LibraryServiceTest {

    @Mock private LibraryCategoryRepository categoryRepository;
    @Mock private LibraryResourceRepository resourceRepository;
    @Mock private BookBorrowingRepository borrowingRepository;
    @Mock private StudentRepository studentRepository;

    private LibraryService libraryService;

    @BeforeEach
    void setUp() {
        libraryService = new LibraryService(categoryRepository, resourceRepository, borrowingRepository, studentRepository);
    }

    @Test
    void issueBookRejectsWhenNoCopiesAvailable() {
        UUID instId = UUID.randomUUID();
        UUID resId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();

        LibraryResource book = new LibraryResource();
        book.setTotalCopies(2);
        book.setAvailableCopies(0);

        when(resourceRepository.findByIdAndInstitutionId(resId, instId)).thenReturn(Optional.of(book));
        when(studentRepository.findByIdAndInstitutionId(studentId, instId)).thenReturn(Optional.of(new Student()));

        IssueBookRequest req = new IssueBookRequest(resId, studentId, LocalDate.now(), LocalDate.now().plusDays(7), null);
        assertThatThrownBy(() -> libraryService.issueBook(instId, req, UUID.randomUUID()))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("currently borrowed");
    }

    @Test
    void returnBookIncrementsAvailableCopiesAndCalculatesOverdueFine() {
        UUID instId = UUID.randomUUID();
        UUID borrowingId = UUID.randomUUID();
        UUID resId = UUID.randomUUID();

        LibraryResource book = new LibraryResource();
        ReflectionTestUtils.setField(book, "id", resId);
        book.setTotalCopies(10);
        book.setAvailableCopies(9);

        BookBorrowing borrowing = new BookBorrowing();
        ReflectionTestUtils.setField(borrowing, "id", borrowingId);
        borrowing.setInstitutionId(instId);
        borrowing.setResourceId(resId);
        borrowing.setIssueDate(LocalDate.of(2026, 11, 1));
        borrowing.setDueDate(LocalDate.of(2026, 11, 8));
        borrowing.setStatus(BookBorrowing.Status.ISSUED);

        when(borrowingRepository.findByIdAndInstitutionId(borrowingId, instId)).thenReturn(Optional.of(borrowing));
        when(resourceRepository.findByIdAndInstitutionId(resId, instId)).thenReturn(Optional.of(book));
        when(borrowingRepository.save(any(BookBorrowing.class))).thenAnswer(inv -> inv.getArgument(0));

        // Returned 3 days late -> 3 * UGX 1,000 = UGX 3,000 fine
        BorrowingDto returned = libraryService.returnBook(
                instId, borrowingId, new ReturnBookRequest(LocalDate.of(2026, 11, 11), "Good", null, "Returned")
        );

        assertThat(returned.status()).isEqualTo("RETURNED");
        assertThat(returned.fineAmount()).isEqualByComparingTo(new BigDecimal("3000.00"));
        assertThat(book.getAvailableCopies()).isEqualTo(10);
    }
}
