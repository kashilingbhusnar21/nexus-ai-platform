package com.nexusai.platform.service;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class GeminiService {

    private final ChatClient.Builder chatClientBuilder;

    public String generateContent(String userPrompt) {
        log.info("Generating content for prompt (length={})", userPrompt == null ? 0 : userPrompt.length());
        try {
            return chatClientBuilder.build()
                    .prompt()
                    .user(userPrompt)
                    .call()
                    .content();
        } catch (Exception e) {
            log.error("Error calling Gemini API", e);
            throw new RuntimeException("Failed to generate content", e);
        }
    }
}

