package com.aman.docqa.qa;

import java.util.UUID;

import com.aman.docqa.qa.dto.AskQuestionRequest;
import com.aman.docqa.qa.dto.QuestionResponse;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/questions")
public class QuestionController {

    private final QaService qaService;

    public QuestionController(QaService qaService) {
        this.qaService = qaService;
    }

    @PostMapping
    public QuestionResponse ask(
            @AuthenticationPrincipal Jwt jwt,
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
