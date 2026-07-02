package com.karpay.ach.controller;

import com.karpay.ach.dto.request.CreateValidationRequest;
import com.karpay.ach.dto.response.ValidationResponse;
import com.karpay.ach.security.AuthenticatedUser;
import com.karpay.ach.service.ValidationCreationResult;
import com.karpay.ach.service.ValidationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Tag(name = "Validations", description = "Create and query ACH bank account validation requests")
@RestController
@RequestMapping("/api/v1/validations")
public class ValidationController {

    private final ValidationService validationService;

    public ValidationController(ValidationService validationService) {
        this.validationService = validationService;
    }

    @Operation(summary = "Create a bank account validation request",
            description = "Idempotent: repeating the same request (same Idempotency-Key header, or same " +
                    "customerDocument/bankCode/accountNumber/accountType within the TTL window) returns the " +
                    "original validation with 200 instead of creating a new one.")
    @PostMapping
    @PreAuthorize("hasAnyRole('FINTECH','ADMIN')")
    public ResponseEntity<ValidationResponse> create(@Valid @RequestBody CreateValidationRequest request,
                                                      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                                      @AuthenticationPrincipal AuthenticatedUser user) {
        ValidationCreationResult result = validationService.createValidation(
                request, idempotencyKey, user.username(), user.fintechId());

        HttpStatus status = result.newlyCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.response());
    }

    @Operation(summary = "Get the current status of a validation request")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('FINTECH','ADMIN','AUDITOR')")
    public ResponseEntity<ValidationResponse> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(validationService.getValidation(id));
    }
}
