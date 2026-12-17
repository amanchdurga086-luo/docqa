package com.aman.docqa.qa;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.aman.docqa.common.error.GlobalExceptionHandler;
import com.aman.docqa.common.error.ProblemDetailsFactory;
import com.aman.docqa.common.error.SecurityProblemHandler;
import com.aman.docqa.common.logging.RequestIdFilter;
import com.aman.docqa.config.SecurityConfig;
import com.aman.docqa.qa.dto.CitationResponse;
import com.aman.docqa.qa.dto.QuestionResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(QuestionController.class)
@Import({ SecurityConfig.class, SecurityProblemHandler.class, GlobalExceptionHandler.class, ProblemDetailsFactory.class, RequestIdFilter.class })
@TestPropertySource(properties = "app.jwt.secret=test-jwt-secret-must-be-at-least-32-bytes-long")
class QuestionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private QaService qaService;

    @Test
    void askRequiresAuthentication() throws Exception {
        mockMvc.perform(post("/api/v1/questions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is a process?\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void askReturnsGroundedAnswerAndCitations() throws Exception {
        var userId = UUID.randomUUID();
        var docId = UUID.randomUUID();
        var response = new QuestionResponse(
                true,
                "A process is an independent program in execution.",
                List.of(new CitationResponse(docId, "os-notes.pdf", 12, "A thread is the smallest unit...")));

        when(qaService.ask(userId, "What is a process?")).thenReturn(response);

        mockMvc.perform(post("/api/v1/questions")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is a process?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(true))
                .andExpect(jsonPath("$.answer").value("A process is an independent program in execution."))
                .andExpect(jsonPath("$.citations[0].documentId").value(docId.toString()))
                .andExpect(jsonPath("$.citations[0].filename").value("os-notes.pdf"))
                .andExpect(jsonPath("$.citations[0].page").value(12))
                .andExpect(jsonPath("$.citations[0].snippet").value("A thread is the smallest unit..."));
    }

    @Test
    void askReturnsStandardNotFoundResponseWith200Ok() throws Exception {
        var userId = UUID.randomUUID();
        when(qaService.ask(userId, "What is quantum gravity?")).thenReturn(QuestionResponse.notFound());

        mockMvc.perform(post("/api/v1/questions")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is quantum gravity?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.found").value(false))
                .andExpect(jsonPath("$.answer").value(QuestionResponse.NOT_FOUND_ANSWER))
                .andExpect(jsonPath("$.citations").isEmpty());
    }

    @Test
    void askRejectsInvalidQuestionLengthsAndBlankInput() throws Exception {
        var userId = UUID.randomUUID();

        mockMvc.perform(post("/api/v1/questions")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"  ab  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(post("/api/v1/questions")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    void askReturns503LlmUnavailableWhenAiServiceFails() throws Exception {
        var userId = UUID.randomUUID();
        when(qaService.ask(userId, "What is virtual memory?"))
                .thenThrow(new LlmUnavailableException("Gemini down", new RuntimeException("503")));

        mockMvc.perform(post("/api/v1/questions")
                        .with(jwt().jwt(token -> token.subject(userId.toString())))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"What is virtual memory?\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errorCode").value("LLM_UNAVAILABLE"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }
}
