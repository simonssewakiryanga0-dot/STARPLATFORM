package com.starplatform.common.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * Thrown strictly AFTER password verification succeeds when a user belongs to
 * multiple active institutions and did not supply an institutionCode.
 * Returns the authorized school choices so clients can show a school picker
 * without forcing the user to re-type their password.
 */
public class MultiInstitutionSelectionException extends StarPlatformException {

    public record InstitutionOption(String code, String name, String type) {
    }

    private final List<InstitutionOption> institutions;

    public MultiInstitutionSelectionException(List<InstitutionOption> institutions) {
        super(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INSTITUTION_CODE_REQUIRED",
                "Your account belongs to multiple schools. Please select a school to continue."
        );
        this.institutions = institutions;
    }

    public List<InstitutionOption> getInstitutions() {
        return institutions;
    }
}
