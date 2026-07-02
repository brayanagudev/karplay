package com.karpay.ach.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private final JwtService jwtService = new JwtService(
            "test-secret-key-with-at-least-256-bits-for-hmac-sha-signing", 60);

    @Test
    void generatesTokenWithUsernameRoleAndFintechId() {
        UUID fintechId = UUID.randomUUID();
        String token = jwtService.generateToken("fintech1", "FINTECH", fintechId);

        assertThat(jwtService.extractUsername(token)).isEqualTo("fintech1");
        assertThat(jwtService.extractRole(token)).isEqualTo("FINTECH");
        assertThat(jwtService.extractFintechId(token)).isEqualTo(fintechId);
        assertThat(jwtService.isTokenValid(token, "fintech1")).isTrue();
    }

    @Test
    void omitsFintechIdClaimWhenNull() {
        String token = jwtService.generateToken("admin", "ADMIN", null);

        assertThat(jwtService.extractFintechId(token)).isNull();
    }

    @Test
    void rejectsTokenForDifferentUsername() {
        String token = jwtService.generateToken("fintech1", "FINTECH", null);

        assertThat(jwtService.isTokenValid(token, "someone-else")).isFalse();
    }

    @Test
    void rejectsTokenSignedWithADifferentSecret() {
        JwtService other = new JwtService("another-completely-different-secret-key-256-bits-min", 60);
        String token = other.generateToken("fintech1", "FINTECH", null);

        assertThatThrownBy(() -> jwtService.extractUsername(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenIsRejected() throws InterruptedException {
        JwtService shortLived = new JwtService("test-secret-key-with-at-least-256-bits-for-hmac-sha-signing", 0);
        String token = shortLived.generateToken("fintech1", "FINTECH", null);

        Thread.sleep(1100);

        assertThatThrownBy(() -> shortLived.isTokenValid(token, "fintech1")).isInstanceOf(JwtException.class);
    }
}
