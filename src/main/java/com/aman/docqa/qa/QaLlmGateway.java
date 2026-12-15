package com.aman.docqa.qa;

import org.springframework.ai.chat.prompt.Prompt;

/**
 * Integration boundary for generating grounded answers from a constructed prompt.
 */
public interface QaLlmGateway {

    LlmAnswer generateAnswer(Prompt prompt);
}
