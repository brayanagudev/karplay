package com.karpay.ach.domain;

import com.karpay.ach.domain.enums.ValidationStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "validations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Validation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Eager on purpose: every API response needs the account's bank code/number, and this is a
    // cheap to-one join - avoids LazyInitializationException once the persistence context that
    // loaded the Validation has closed (open-in-view is disabled).
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private BankAccount account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "fintech_id")
    private Fintech fintech;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "idempotency_key", length = 200, unique = true)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private ValidationStatus status = ValidationStatus.PENDING;

    @Column(name = "ach_reference", length = 100)
    private String achReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private Instant updatedAt = Instant.now();
}
