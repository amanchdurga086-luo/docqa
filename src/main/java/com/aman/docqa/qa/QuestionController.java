package com.aman.docqa.qa;

import java.util.UUID;

import com.aman.docqa.qa.dto.AskQuestionRequest;
import com.aman.docqa.qa.dto.QuestionResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/questions")
@Tag(name = "Questions", description = "Ask grounded questions across READY documents")
@SecurityRequirement(name = "bearerAuth")
public class QuestionController {

    private final QaService qaService;

    public QuestionController(QaService qaService) {
        this.qaService = qaService;
    }

    @PostMapping
    @Operation(summary = "Ask a question and receive a cited answer or not-found response")
    public QuestionResponse ask(
            @Parameter(hidden = true) @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody AskQuestionRequest request) {
        return qaService.ask(currentUserId(jwt), request.question());
    }

    private UUID currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new IllegalStateException("Authenticated JWT subject is missing.");
        }
        return UUID.fromString(jwt.getSubject());
    }
}
