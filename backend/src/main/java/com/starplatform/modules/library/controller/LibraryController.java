package com.starplatform.modules.library.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.library.dto.LibraryDtos.BorrowingDto;
import com.starplatform.modules.library.dto.LibraryDtos.CategoryDto;
import com.starplatform.modules.library.dto.LibraryDtos.CreateCategoryRequest;
import com.starplatform.modules.library.dto.LibraryDtos.CreateResourceRequest;
import com.starplatform.modules.library.dto.LibraryDtos.IssueBookRequest;
import com.starplatform.modules.library.dto.LibraryDtos.ResourceDto;
import com.starplatform.modules.library.dto.LibraryDtos.ReturnBookRequest;
import com.starplatform.modules.library.service.LibraryService;
import com.starplatform.security.StarPrincipal;
import com.starplatform.security.TenantGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/library")
@Tag(name = "Digital & Physical Library", description = "Books, digital learning materials, issue/return tracking, and overdue fines")
public class LibraryController {

    private final LibraryService libraryService;

    public LibraryController(LibraryService libraryService) {
        this.libraryService = libraryService;
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('library.read')")
    @Operation(summary = "List library categories")
    public ResponseEntity<ApiResponse<List<CategoryDto>>> listCategories(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Categories retrieved", libraryService.listCategories(institutionId)));
    }

    @PostMapping("/categories")
    @PreAuthorize("hasAuthority('library.manage')")
    @Operation(summary = "Create library category")
    public ResponseEntity<ApiResponse<CategoryDto>> createCategory(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateCategoryRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Category created", libraryService.createCategory(institutionId, request)));
    }

    @GetMapping("/resources")
    @PreAuthorize("hasAuthority('library.read')")
    @Operation(summary = "Browse active books and digital learning resources")
    public ResponseEntity<ApiResponse<List<ResourceDto>>> listResources(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Library resources retrieved", libraryService.listResources(institutionId)));
    }

    @PostMapping("/resources")
    @PreAuthorize("hasAuthority('library.manage')")
    @Operation(summary = "Add a physical book or digital resource")
    public ResponseEntity<ApiResponse<ResourceDto>> addResource(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody CreateResourceRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Library resource added", libraryService.addResource(institutionId, request, principal.userId())));
    }

    @GetMapping("/borrowings")
    @PreAuthorize("hasAuthority('library.manage')")
    @Operation(summary = "List book issue & return transactions")
    public ResponseEntity<ApiResponse<List<BorrowingDto>>> listBorrowings(@AuthenticationPrincipal StarPrincipal principal) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Borrowing records retrieved", libraryService.listBorrowings(institutionId)));
    }

    @PostMapping("/borrowings/issue")
    @PreAuthorize("hasAuthority('library.manage')")
    @Operation(summary = "Issue a physical book to a student")
    public ResponseEntity<ApiResponse<BorrowingDto>> issueBook(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody IssueBookRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Book issued successfully", libraryService.issueBook(institutionId, request, principal.userId())));
    }

    @PostMapping("/borrowings/{id}/return")
    @PreAuthorize("hasAuthority('library.manage')")
    @Operation(summary = "Record book return and calculate any overdue fine")
    public ResponseEntity<ApiResponse<BorrowingDto>> returnBook(
            @AuthenticationPrincipal StarPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) ReturnBookRequest request
    ) {
        UUID institutionId = TenantGuard.requireInstitutionId(principal);
        return ResponseEntity.ok(ApiResponse.ok("Book return recorded", libraryService.returnBook(institutionId, id, request)));
    }
}
