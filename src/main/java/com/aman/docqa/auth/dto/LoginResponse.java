package com.aman.docqa.auth.dto;

public record LoginResponse(String accessToken, String tokenType, long expiresIn) {
}
