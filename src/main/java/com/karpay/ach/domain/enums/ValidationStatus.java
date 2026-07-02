package com.karpay.ach.domain.enums;

public enum ValidationStatus {
    /** Persisted, not yet sent to ACH. */
    PENDING,
    /** ACH accepted the request and is processing it asynchronously. */
    PROCESSING,
    /** ACH confirmed the bank account via the webhook. */
    APPROVED,
    /** ACH rejected the bank account via the webhook. */
    DECLINED,
    /** ACH could not be reached after retries / circuit breaker is open. */
    FAILED
}
