package com.karpay.ach.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.InvalidKeyException;
import java.util.HexFormat;

/**
 * Signs / verifies ACH webhook payloads with HMAC-SHA256. A real ACH provider would sign its
 * webhook deliveries with a shared secret rather than a JWT (the caller is not our identity
 * system) - this is the simulator-side equivalent so the webhook can validate authenticity.
 */
@Service
public class HmacSignatureService {

    private final String secret;

    public HmacSignatureService(@Value("${app.ach.webhook-hmac-secret}") String secret) {
        this.secret = secret;
    }

    public String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Unable to compute HMAC signature", e);
        }
    }

    public boolean isValid(String payload, String signature) {
        if (signature == null) {
            return false;
        }
        String expected = sign(payload);
        return java.security.MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8));
    }
}
