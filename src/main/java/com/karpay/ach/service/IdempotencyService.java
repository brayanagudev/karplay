package com.karpay.ach.service;

import com.karpay.ach.dto.request.CreateValidationRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Implements the "same request within seconds" idempotency requirement (Part 3):
 * a fast Redis cache maps an idempotency key -> validationId with a TTL, so a repeated request
 * returns the original result instead of hitting the database. The `validations.idempotency_key`
 * unique constraint is the durable backstop for the race where two requests arrive concurrently
 * before either has been cached (see ValidationService, which catches the constraint violation).
 */
@Service
public class IdempotencyService {

    private static final String CACHE_PREFIX = "idem:";

    private final StringRedisTemplate redisTemplate;
    private final Duration ttl;

    public IdempotencyService(StringRedisTemplate redisTemplate,
                               @Value("${app.idempotency.ttl-hours}") long ttlHours) {
        this.redisTemplate = redisTemplate;
        this.ttl = Duration.ofHours(ttlHours);
    }

    /** Uses the client-supplied Idempotency-Key header when present, otherwise derives a
     *  deterministic key from the request fields so near-duplicate submissions still collide. */
    public String resolveKey(String headerKey, CreateValidationRequest request) {
        if (headerKey != null && !headerKey.isBlank()) {
            return headerKey.trim();
        }
        String raw = String.join("|", request.customerDocument(), request.bankCode(),
                request.accountNumber(), String.valueOf(request.accountType()));
        return "auto:" + sha256Hex(raw);
    }

    public Optional<UUID> getCachedValidationId(String key) {
        String value = redisTemplate.opsForValue().get(CACHE_PREFIX + key);
        return Optional.ofNullable(value).map(UUID::fromString);
    }

    public void cacheValidationId(String key, UUID validationId) {
        redisTemplate.opsForValue().set(CACHE_PREFIX + key, validationId.toString(), ttl);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
