package com.aman.docqa.qa.dto;

import java.util.List;

public record QuestionResponse(
        boolean found,
        String answer,
        List<CitationResponse> citations) {

    public static final String NOT_FOUND_ANSWER = "I couldn't find this in your documents.";

    public static QuestionResponse notFound() {
        return new QuestionResponse(false, NOT_FOUND_ANSWER, List.of());
    }
}
