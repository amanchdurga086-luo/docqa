package com.aman.docqa.qa;

import java.util.List;

/**
 * Parsed structured response returned by the LLM before source-number validation.
 */
public record LlmAnswer(boolean found, String answer, List<Integer> sources) {
}
