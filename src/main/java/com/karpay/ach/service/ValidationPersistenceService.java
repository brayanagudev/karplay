package com.karpay.ach.service;

import com.karpay.ach.domain.BankAccount;
import com.karpay.ach.domain.Customer;
import com.karpay.ach.domain.Fintech;
import com.karpay.ach.domain.Validation;
import com.karpay.ach.domain.enums.ValidationStatus;
import com.karpay.ach.dto.request.CreateValidationRequest;
import com.karpay.ach.events.ValidationDomainEvent;
import com.karpay.ach.exception.ValidationNotFoundException;
import com.karpay.ach.repository.BankAccountRepository;
import com.karpay.ach.repository.CustomerRepository;
import com.karpay.ach.repository.FintechRepository;
import com.karpay.ach.repository.ValidationRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the transactional boundaries around {@link Validation} writes/reads. Kept as a separate
 * bean (rather than methods on {@link ValidationService}) so its {@code @Transactional} methods
 * go through the Spring proxy even when invoked from the orchestrator - a same-class self-call
 * would silently skip the proxy and the transaction/AFTER_COMMIT event would never fire.
 */
@Service
public class ValidationPersistenceService {

    private final ValidationRepository validationRepository;
    private final CustomerRepository customerRepository;
    private final BankAccountRepository bankAccountRepository;
    private final FintechRepository fintechRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;

    public ValidationPersistenceService(ValidationRepository validationRepository,
                                         CustomerRepository customerRepository,
                                         BankAccountRepository bankAccountRepository,
                                         FintechRepository fintechRepository,
                                         AuditService auditService,
                                         ApplicationEventPublisher eventPublisher) {
        this.validationRepository = validationRepository;
        this.customerRepository = customerRepository;
        this.bankAccountRepository = bankAccountRepository;
        this.fintechRepository = fintechRepository;
        this.auditService = auditService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Validation createPending(CreateValidationRequest request, String idempotencyKey, String actor, UUID fintechId) {
        Customer customer = customerRepository.findByDocumentNumber(request.customerDocument())
                .orElseGet(() -> customerRepository.save(Customer.builder()
                        .documentNumber(request.customerDocument())
                        .documentType("UNKNOWN")
                        .build()));

        BankAccount account = bankAccountRepository.findByCustomerIdAndBankCodeAndAccountNumberAndAccountType(
                        customer.getId(), request.bankCode(), request.accountNumber(), request.accountType())
                .orElseGet(() -> bankAccountRepository.save(BankAccount.builder()
                        .customer(customer)
                        .bankCode(request.bankCode())
                        .accountType(request.accountType())
                        .accountNumber(request.accountNumber())
                        .build()));

        Fintech fintech = fintechId != null ? fintechRepository.findById(fintechId).orElse(null) : null;

        Validation validation = Validation.builder()
                .account(account)
                .fintech(fintech)
                .requestId(UUID.randomUUID())
                .idempotencyKey(idempotencyKey)
                .status(ValidationStatus.PENDING)
                .build();

        validation = validationRepository.saveAndFlush(validation);

        auditService.record("VALIDATION", validation.getId().toString(), "CREATED", actor, request);
        eventPublisher.publishEvent(ValidationDomainEvent.created(validation.getId(), validation.getStatus().name(), null));

        return validation;
    }

    @Transactional
    public Validation finalizeAchSubmission(UUID validationId, ValidationStatus status, String achReference, String actor) {
        Validation validation = validationRepository.findById(validationId)
                .orElseThrow(() -> new ValidationNotFoundException(validationId));

        validation.setStatus(status);
        validation.setAchReference(achReference);
        validation.setUpdatedAt(Instant.now());
        validation = validationRepository.save(validation);

        auditService.record("VALIDATION", validation.getId().toString(), "ACH_" + status.name(), actor,
                Map.of("achReference", achReference == null ? "" : achReference));
        eventPublisher.publishEvent(ValidationDomainEvent.statusChanged(validation.getId(), status.name(), achReference));

        return validation;
    }

    @Transactional(readOnly = true)
    public Validation getById(UUID id) {
        return validationRepository.findById(id)
                .orElseThrow(() -> new ValidationNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Validation findByIdempotencyKey(String key) {
        return validationRepository.findByIdempotencyKey(key).orElse(null);
    }
}
