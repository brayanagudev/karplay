package com.karpay.ach.service;

import com.karpay.ach.dto.response.ValidationResponse;

/** Lets the controller pick 201 (genuinely new) vs 200 (idempotent replay) per Part 3. */
public record ValidationCreationResult(ValidationResponse response, boolean newlyCreated) {
}
