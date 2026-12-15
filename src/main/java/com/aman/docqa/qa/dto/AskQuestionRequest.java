package com.aman.docqa.qa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AskQuestionRequest(
        @NotBlank @Size(min = 3, max = 1000) String question) {

    public AskQuestionRequest {
        question = question == null ? null : question.trim();
    }
}
