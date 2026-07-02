package com.karpay.ach.dto.response;

import com.karpay.ach.domain.Validation;

import java.time.Instant;
import java.util.UUID;

public record ValidationResponse(
        UUID validationId,
        String status,
        String bankCode,
        String accountNumber,
        String achReference,
        Instant createdAt,
        Instant updatedAt
) {
    public static ValidationResponse from(Validation validation) {
        return new ValidationResponse(
                validation.getId(),
                validation.getStatus().name(),
                validation.getAccount().getBankCode(),
                maskAccountNumber(validation.getAccount().getAccountNumber()),
                validation.getAchReference(),
                validation.getCreatedAt(),
                validation.getUpdatedAt()
        );
    }

    private static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.length() <= 4) {
            return accountNumber;
        }
        int visible = 4;
        return "*".repeat(accountNumber.length() - visible) + accountNumber.substring(accountNumber.length() - visible);
    }
}
