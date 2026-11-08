package com.nexusai.platform.multimodal;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ImageAnalyzeRequest;
import com.nexusai.platform.exception.SwValidationException;
import com.nexusai.platform.prompt.PromptResourceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class DefaultMultimodalAiServiceTest {

    private DefaultMultimodalAiService service;

    @BeforeEach
    void setUp() {
        ChatClient.Builder chatClientBuilder = mock(ChatClient.Builder.class);
        PromptResourceService prompts = mock(PromptResourceService.class);
        AiProperties aiProperties = new AiProperties(
                "google-genai",
                new AiProperties.Chat("gemini-2.5-flash", 0.7d, 2048, 30000L, 5));
        service = new DefaultMultimodalAiService(chatClientBuilder, aiProperties, prompts);
    }

    @Test
    @DisplayName("a null request is rejected with a validation error")
    void nullRequestIsRejected() {
        assertThrows(SwValidationException.class, () -> service.analyzeImage(null).block());
    }

    @Test
    @DisplayName("a request without imageUrl or imageBase64 is rejected")
    void neitherImageSourceIsRejected() {
        ImageAnalyzeRequest request =
                new ImageAnalyzeRequest("describe this", null, null, null, null, null);

        assertThrows(SwValidationException.class, () -> service.analyzeImage(request).block());
    }

    @Test
    @DisplayName("providing both imageUrl and imageBase64 is rejected")
    void bothImageSourcesIsRejected() {
        ImageAnalyzeRequest request =
                new ImageAnalyzeRequest("describe this", "http://example.com/a.png", "aGVsbG8=", null, null, null);

        assertThrows(SwValidationException.class, () -> service.analyzeImage(request).block());
    }

    @Test
    @DisplayName("an unsupported contentType is rejected")
    void unsupportedContentTypeIsRejected() {
        ImageAnalyzeRequest request =
                new ImageAnalyzeRequest("describe this", "http://example.com/a.png", null, "text/plain", null, null);

        assertThrows(SwValidationException.class, () -> service.analyzeImage(request).block());
    }

    @Test
    @DisplayName("an imageUrl with a non http(s)/data scheme is rejected")
    void nonHttpSchemeIsRejected() {
        ImageAnalyzeRequest request =
                new ImageAnalyzeRequest("describe this", "ftp://example.com/a.png", null, null, null, null);

        assertThrows(SwValidationException.class, () -> service.analyzeImage(request).block());
    }
}
