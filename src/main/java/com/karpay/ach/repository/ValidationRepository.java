package com.karpay.ach.repository;

import com.karpay.ach.domain.Validation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ValidationRepository extends JpaRepository<Validation, UUID> {

    Optional<Validation> findByIdempotencyKey(String idempotencyKey);

    Optional<Validation> findByAchReference(String achReference);
}
