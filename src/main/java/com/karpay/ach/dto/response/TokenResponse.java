package com.karpay.ach.dto.response;

public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds) {
}
