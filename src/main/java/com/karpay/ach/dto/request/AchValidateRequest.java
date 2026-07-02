package com.karpay.ach.dto.request;

/** Payload sent to the (simulated) external ACH POST /ach/validate endpoint. */
public record AchValidateRequest(String customerDocument, String bankCode, String accountType, String accountNumber) {
}
