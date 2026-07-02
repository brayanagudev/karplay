package com.karpay.ach.dto.request;

import com.karpay.ach.domain.enums.AccountType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record CreateValidationRequest(

        @NotBlank(message = "customerDocument is required")
        @Pattern(regexp = "\\d{5,20}", message = "customerDocument must be numeric, 5-20 digits")
        String customerDocument,

        @NotBlank(message = "bankCode is required")
        @Pattern(regexp = "\\d{2,6}", message = "bankCode must be numeric, 2-6 digits")
        String bankCode,

        @NotNull(message = "accountType is required")
        AccountType accountType,

        @NotBlank(message = "accountNumber is required")
        @Pattern(regexp = "\\d{4,30}", message = "accountNumber must be numeric, 4-30 digits")
        String accountNumber
) {
}
