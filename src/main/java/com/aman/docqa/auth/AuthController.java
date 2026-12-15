package com.aman.docqa.auth;

import java.time.Duration;

import com.aman.docqa.auth.dto.LoginRequest;
import com.aman.docqa.auth.dto.LoginResponse;
import com.aman.docqa.auth.dto.RegisterRequest;
import com.aman.docqa.auth.dto.RegisterResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Account registration and JWT login")
public class AuthController {

    private static final String BEARER_TOKEN_TYPE = "Bearer";

    private final AuthService authService;
    private final JwtService jwtService;

    public AuthController(AuthService authService, JwtService jwtService) {
        this.authService = authService;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        var user = authService.register(request.email(), request.password());
        var response = new RegisterResponse(user.getId(), user.getEmail(), user.getCreatedAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate and receive a 60-minute Bearer JWT")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        var accessToken = authService.login(request.email(), request.password());
        var expiresIn = Duration.ofMinutes(jwtService.getExpiryMinutes()).toSeconds();
        return new LoginResponse(accessToken, BEARER_TOKEN_TYPE, expiresIn);
    }
}
