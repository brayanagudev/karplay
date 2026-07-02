package com.karpay.ach.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HmacSignatureServiceTest {

    private final HmacSignatureService signatureService = new HmacSignatureService("shared-webhook-secret");

    @Test
    void signatureRoundTripsSuccessfully() {
        String payload = "{\"reference\":\"ACH123456\",\"status\":\"APPROVED\"}";
        String signature = signatureService.sign(payload);

        assertThat(signatureService.isValid(payload, signature)).isTrue();
    }

    @Test
    void detectsTamperedPayload() {
        String payload = "{\"reference\":\"ACH123456\",\"status\":\"APPROVED\"}";
        String signature = signatureService.sign(payload);

        String tampered = payload.replace("APPROVED", "DECLINED");

        assertThat(signatureService.isValid(tampered, signature)).isFalse();
    }

    @Test
    void rejectsMissingSignature() {
        assertThat(signatureService.isValid("{\"a\":1}", null)).isFalse();
    }

    @Test
    void rejectsSignatureFromADifferentSecret() {
        String payload = "{\"reference\":\"ACH123456\",\"status\":\"APPROVED\"}";
        String wrongSignature = new HmacSignatureService("another-secret").sign(payload);

        assertThat(signatureService.isValid(payload, wrongSignature)).isFalse();
    }
}
