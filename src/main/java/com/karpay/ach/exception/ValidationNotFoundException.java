package com.karpay.ach.exception;

import java.util.UUID;

public class ValidationNotFoundException extends RuntimeException {

    public ValidationNotFoundException(UUID id) {
        super("Validation not found: " + id);
    }

    public static ValidationNotFoundException forAchReference(String achReference) {
        return new ValidationNotFoundException("No validation found for ACH reference: " + achReference);
    }

    private ValidationNotFoundException(String message) {
        super(message);
    }
}
