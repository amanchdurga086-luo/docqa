package com.aman.docqa.auth;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import com.aman.docqa.common.error.GlobalExceptionHandler;
import com.aman.docqa.common.error.ProblemDetailsFactory;
import com.aman.docqa.common.error.SecurityProblemHandler;
import com.aman.docqa.common.logging.RequestIdFilter;
import com.aman.docqa.config.SecurityConfig;
import com.aman.docqa.document.DocumentController;
import com.aman.docqa.document.DocumentService;
import com.aman.docqa.user.User;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({ AuthController.class, DocumentController.class })
@Import({
        SecurityConfig.class,
        SecurityProblemHandler.class,
        JwtService.class,
        GlobalExceptionHandler.class,
        ProblemDetailsFactory.class,
        RequestIdFilter.class
})
@TestPropertySource(properties = {
        "app.jwt.secret=test-jwt-secret-must-be-at-least-32-bytes-long",
        "app.jwt.expiry-minutes=60"
})
class AuthControllerTest {

    private static final String JWT_SECRET = "test-jwt-secret-must-be-at-least-32-bytes-long";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private DocumentService documentService;

    @Test
    void registerCreatesUserWithoutAuthAndReturnsCreatedDto() throws Exception {
        var userId = UUID.randomUUID();
        var createdAt = Instant.parse("2026-12-08T10:15:42Z");
        var user = new User("aman@example.com", "bcrypt-hash");
        ReflectionTestUtils.setField(user, "id", userId);
        ReflectionTestUtils.setField(user, "createdAt", createdAt);

        when(authService.register("aman@example.com", "a-strong-password")).thenReturn(user);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "aman@example.com",
                                  "password": "a-strong-password"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.email").value("aman@example.com"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-08T10:15:42Z"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void registerReturnsValidationProblemDetailForInvalidFieldsAndEchoesRequestId() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .header(RequestIdFilter.REQUEST_ID_HEADER, "req-auth-val-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "not-an-email",
                                  "password": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(RequestIdFilter.REQUEST_ID_HEADER, "req-auth-val-1"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.traceId").value("req-auth-val-1"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void registerRejectsPasswordLongerThanBcryptLimit() throws Exception {
        var tooLongPassword = "a".repeat(73);

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "aman@example.com",
                                  "password": "%s"
                                }
                                """.formatted(tooLongPassword)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    void registerReturnsConflictProblemDetailWhenEmailAlreadyExists() throws Exception {
        when(authService.register("aman@example.com", "a-strong-password"))
                .thenThrow(new EmailAlreadyExistsException("aman@example.com"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "aman@example.com",
                                  "password": "a-strong-password"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("EMAIL_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void loginReturnsBearerTokenAndExpiry() throws Exception {
        when(authService.login("aman@example.com", "a-strong-password"))
                .thenReturn("eyJhbGciOiJIUzI1NiJ9.payload.sig");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "aman@example.com",
                                  "password": "a-strong-password"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("eyJhbGciOiJIUzI1NiJ9.payload.sig"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    void loginReturnsGenericInvalidCredentialsProblemDetail() throws Exception {
        when(authService.login("aman@example.com", "wrong-password"))
                .thenThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "aman@example.com",
                                  "password": "wrong-password"
                                }
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.detail").value("Invalid email or password."))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void protectedEndpointAcceptsSignedJwtFromJwtService() throws Exception {
        var userId = UUID.randomUUID();
        var token = jwtService.issueToken(userId);
        when(documentService.list(userId, 0, 20))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void protectedEndpointRejectsMissingMalformedWrongSecretAndExpiredTokens() throws Exception {
        var userId = UUID.randomUUID();
        var wrongSecretToken = signToken(
                userId,
                Instant.now().plus(10, ChronoUnit.MINUTES),
                "wrong-secret-key-must-also-be-at-least-32-bytes");
        var expiredToken = signToken(
                userId,
                Instant.now().minus(5, ChronoUnit.MINUTES),
                JWT_SECRET);

        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer " + wrongSecretToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(get("/api/v1/documents")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    private String signToken(UUID userId, Instant expiresAt, String secret) throws Exception {
        var issuedAt = expiresAt.minus(60, ChronoUnit.MINUTES);
        var claims = new JWTClaimsSet.Builder()
                .subject(userId.toString())
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();
        var signedJwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        signedJwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return signedJwt.serialize();
    }
}
