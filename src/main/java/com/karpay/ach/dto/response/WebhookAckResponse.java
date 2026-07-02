package com.karpay.ach.dto.response;

/** Small acknowledgment body for the ACH webhook - not required by ACH itself, but makes manual/Bruno testing legible. */
public record WebhookAckResponse(boolean processed, String reference, String status, String message) {

    public static WebhookAckResponse applied(String reference, String status) {
        return new WebhookAckResponse(true, reference, status, "Validation status updated");
    }

    public static WebhookAckResponse duplicate(String reference, String status) {
        return new WebhookAckResponse(false, reference, status, "Duplicate delivery ignored (already processed)");
    }
}
