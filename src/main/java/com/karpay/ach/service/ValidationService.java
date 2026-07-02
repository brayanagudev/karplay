package com.karpay.ach.service;

import com.karpay.ach.domain.Validation;
import com.karpay.ach.domain.enums.ValidationStatus;
import com.karpay.ach.dto.request.AchValidateRequest;
import com.karpay.ach.dto.request.CreateValidationRequest;
import com.karpay.ach.dto.response.AchValidateResponse;
import com.karpay.ach.dto.response.ValidationResponse;
import com.karpay.ach.exception.AchServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Orchestrates the "validate a bank account" business flow (Part 1, points 1-7):
 * idempotency check -> persist PENDING -> call ACH -> persist final submission state.
 * Deliberately NOT @Transactional itself: the ACH call is a slow external I/O operation and must
 * not be made while holding a database transaction open (see {@link ValidationPersistenceService}).
 */
@Service
public class ValidationService {

    private static final Logger log = LoggerFactory.getLogger(ValidationService.class);

    private final ValidationPersistenceService persistenceService;
    private final IdempotencyService idempotencyService;
    private final AchClient achClient;

    public ValidationService(ValidationPersistenceService persistenceService,
                              IdempotencyService idempotencyService,
                              AchClient achClient) {
        this.persistenceService = persistenceService;
        this.idempotencyService = idempotencyService;
        this.achClient = achClient;
    }

    public ValidationCreationResult createValidation(CreateValidationRequest request, String idempotencyKeyHeader,
                                                       String actor, UUID fintechId) {
        String idempotencyKey = idempotencyService.resolveKey(idempotencyKeyHeader, request);

        Optional<UUID> cachedId = idempotencyService.getCachedValidationId(idempotencyKey);
        if (cachedId.isPresent()) {
            log.info("Idempotent replay for key={} -> validationId={}", idempotencyKey, cachedId.get());
            return new ValidationCreationResult(getValidation(cachedId.get()), false);
        }

        Validation validation;
        boolean newlyCreated = true;
        try {
            validation = persistenceService.createPending(request, idempotencyKey, actor, fintechId);
        } catch (DataIntegrityViolationException e) {
            // Concurrent request with the same idempotency key won the race; fall back to it.
            Validation existing = persistenceService.findByIdempotencyKey(idempotencyKey);
            if (existing == null) {
                throw e;
            }
            validation = existing;
            newlyCreated = false;
        }

        idempotencyService.cacheValidationId(idempotencyKey, validation.getId());

        if (validation.getStatus() == ValidationStatus.PENDING) {
            validation = submitToAch(validation, request, actor);
        }

        return new ValidationCreationResult(ValidationResponse.from(validation), newlyCreated);
    }

    private Validation submitToAch(Validation validation, CreateValidationRequest request, String actor) {
        try {
            AchValidateResponse response = achClient.validate(new AchValidateRequest(
                    request.customerDocument(), request.bankCode(), request.accountType().name(), request.accountNumber()));
            return persistenceService.finalizeAchSubmission(validation.getId(), ValidationStatus.PROCESSING, response.reference(), actor);
        } catch (AchServiceException ex) {
            log.warn("Marking validation {} as FAILED: {}", validation.getId(), ex.getMessage());
            return persistenceService.finalizeAchSubmission(validation.getId(), ValidationStatus.FAILED, null, actor);
        }
    }

    public ValidationResponse getValidation(UUID id) {
        return ValidationResponse.from(persistenceService.getById(id));
    }
}
