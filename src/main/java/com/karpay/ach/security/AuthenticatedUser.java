package com.karpay.ach.security;

import java.util.UUID;

/** Principal carried in the SecurityContext once a JWT has been validated by {@link JwtAuthenticationFilter}. */
public record AuthenticatedUser(String username, String role, UUID fintechId) {
}
