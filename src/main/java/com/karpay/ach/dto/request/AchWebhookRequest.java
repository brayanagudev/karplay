package com.karpay.ach.dto.request;

import jakarta.validation.constraints.NotBlank;

public record AchWebhookRequest(
        @NotBlank(message = "reference is required") String reference,
        @NotBlank(message = "status is required") String status
) {
}
