package com.karpay.ach.dto.response;

/** Payload returned by the (simulated) external ACH POST /ach/validate endpoint. */
public record AchValidateResponse(String reference, String status) {
}
