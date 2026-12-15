package com.aman.docqa.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;

import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 and Swagger UI metadata configuration including Bearer JWT authentication.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "DocQA API",
                version = "v1",
                description = "Private AI-powered PDF Q&A service with verifiable document and page citations."))
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT")
public class OpenApiConfig {
}
