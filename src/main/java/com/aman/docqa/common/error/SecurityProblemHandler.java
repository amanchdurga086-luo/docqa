package com.aman.docqa.common.error;

import java.io.IOException;

import tools.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

@Component
public class SecurityProblemHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(SecurityProblemHandler.class);

    private final ObjectMapper objectMapper;
    private final ProblemDetailsFactory problemDetailsFactory;

    public SecurityProblemHandler(ObjectMapper objectMapper, ProblemDetailsFactory problemDetailsFactory) {
        this.objectMapper = objectMapper;
        this.problemDetailsFactory = problemDetailsFactory;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authenticationException) throws IOException {
        LOGGER.warn("event=authentication_rejected");
        write(response, HttpStatus.UNAUTHORIZED, problemDetailsFactory.create(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Unauthorized",
                "Authentication is required.",
                request));
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        LOGGER.warn("event=authorization_rejected");
        write(response, HttpStatus.FORBIDDEN, problemDetailsFactory.create(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Forbidden",
                "You are not allowed to access this resource.",
                request));
    }

    private void write(HttpServletResponse response, HttpStatus status, Object body) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
