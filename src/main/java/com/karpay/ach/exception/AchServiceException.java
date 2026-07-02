package com.karpay.ach.exception;

/** Raised when the ACH client exhausts retries or the circuit breaker is open. */
public class AchServiceException extends RuntimeException {

    public AchServiceException(String message, Throwable cause) {
        super(message, cause);
    }

    public AchServiceException(String message) {
        super(message);
    }
}
