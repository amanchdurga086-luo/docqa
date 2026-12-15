package com.aman.docqa.common.error;

import java.util.List;

import com.aman.docqa.auth.EmailAlreadyExistsException;
import com.aman.docqa.auth.InvalidCredentialsException;
import com.aman.docqa.document.DocumentNotFoundException;
import com.aman.docqa.document.DocumentUploadValidationError;
import com.aman.docqa.document.DocumentUploadValidationException;
import com.aman.docqa.qa.LlmUnavailableException;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemDetailsFactory problemDetailsFactory;

    public GlobalExceptionHandler(ProblemDetailsFactory problemDetailsFactory) {
        this.problemDetailsFactory = problemDetailsFactory;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidation(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more fields are invalid.",
                request);
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .map(this::toValidationError)
                .toList();
        problemDetail.setProperty("errors", errors);
        return response(HttpStatus.BAD_REQUEST, problemDetail);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ProblemDetail> handleMethodValidation(
            HandlerMethodValidationException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more parameters are invalid.",
                request);
        var errors = exception.getParameterValidationResults().stream()
                .flatMap(result -> {
                    var parameterName = result.getMethodParameter().getParameterName();
                    var field = parameterName != null ? parameterName : "parameter";
                    return result.getResolvableErrors().stream()
                            .map(error -> new ValidationError(field, error.getDefaultMessage()));
                })
                .toList();
        problemDetail.setProperty("errors", errors);
        return response(HttpStatus.BAD_REQUEST, problemDetail);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "One or more parameters are invalid.",
                request);
        problemDetail.setProperty("errors", List.of(
                new ValidationError(exception.getName(), "invalid parameter value")));
        return response(HttpStatus.BAD_REQUEST, problemDetail);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleMalformedRequest(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_FAILED",
                "Validation failed",
                "Request body is missing or malformed.",
                request);
        return response(HttpStatus.BAD_REQUEST, problemDetail);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ProblemDetail> handleEmailAlreadyExists(
            EmailAlreadyExistsException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.CONFLICT,
                "EMAIL_ALREADY_EXISTS",
                "Email already exists",
                "An account already exists for this email.",
                request);
        return response(HttpStatus.CONFLICT, problemDetail);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ProblemDetail> handleInvalidCredentials(
            InvalidCredentialsException exception,
            HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Invalid credentials",
                "Invalid email or password.",
                request);
        return response(HttpStatus.UNAUTHORIZED, problemDetail);
    }

    @ExceptionHandler(DocumentNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleDocumentNotFound(
            DocumentNotFoundException exception,
            HttpServletRequest request) {
        return problemResponse(
                HttpStatus.NOT_FOUND,
                "DOCUMENT_NOT_FOUND",
                "Document not found",
                "No document with this id exists.",
                request);
    }

    @ExceptionHandler(DocumentUploadValidationException.class)
    public ResponseEntity<ProblemDetail> handleDocumentUploadValidation(
            DocumentUploadValidationException exception,
            HttpServletRequest request) {
        return switch (exception.getError()) {
            case FILE_MISSING -> problemResponse(
                    HttpStatus.BAD_REQUEST, "FILE_MISSING", "File missing", "A PDF file is required.", request);
            case UNSUPPORTED_FILE_TYPE -> problemResponse(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "UNSUPPORTED_FILE_TYPE",
                    "Unsupported file type",
                    "Only PDF files are supported.",
                    request);
            case FILE_TOO_LARGE -> problemResponse(
                    HttpStatus.CONTENT_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "File too large",
                    "The uploaded file exceeds the configured size limit.",
                    request);
            case DOCUMENT_LIMIT_REACHED -> problemResponse(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "DOCUMENT_LIMIT_REACHED",
                    "Document limit reached",
                    "You have reached the maximum number of documents.",
                    request);
            case DUPLICATE_DOCUMENT -> problemResponse(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_DOCUMENT",
                    "Duplicate document",
                    "This document has already been uploaded.",
                    request);
        };
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxUploadSizeExceeded(HttpServletRequest request) {
        return problemResponse(
                HttpStatus.CONTENT_TOO_LARGE,
                "FILE_TOO_LARGE",
                "File too large",
                "The uploaded file exceeds the configured size limit.",
                request);
    }

    @ExceptionHandler(ServiceBusyException.class)
    public ResponseEntity<ProblemDetail> handleServiceBusy(
            ServiceBusyException exception,
            HttpServletRequest request) {
        LOGGER.warn("event=service_busy errorCode=SERVICE_BUSY");
        return problemResponse(
                HttpStatus.SERVICE_UNAVAILABLE,
                "SERVICE_BUSY",
                "Service busy",
                "Document processing queue is full. Please try again later.",
                request);
    }

    @ExceptionHandler(LlmUnavailableException.class)
    public ResponseEntity<ProblemDetail> handleLlmUnavailable(
            LlmUnavailableException exception,
            HttpServletRequest request) {
        LOGGER.warn("event=llm_unavailable errorCode=LLM_UNAVAILABLE");
        return problemResponse(
                HttpStatus.SERVICE_UNAVAILABLE,
                "LLM_UNAVAILABLE",
                "AI service unavailable",
                "The AI service is temporarily unavailable. Please try again later.",
                request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        var problemDetail = problemDetailsFactory.create(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Internal server error",
                "An unexpected error occurred.",
                request);
        LOGGER.error("event=unexpected_error errorCode=INTERNAL_ERROR", exception);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, problemDetail);
    }

    private ValidationError toValidationError(FieldError fieldError) {
        return new ValidationError(fieldError.getField(), fieldError.getDefaultMessage());
    }

    private ResponseEntity<ProblemDetail> response(HttpStatus status, ProblemDetail problemDetail) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problemDetail);
    }

    private ResponseEntity<ProblemDetail> problemResponse(
            HttpStatus status,
            String errorCode,
            String title,
            String detail,
            HttpServletRequest request) {
        return response(status, problemDetailsFactory.create(status, errorCode, title, detail, request));
    }
}
