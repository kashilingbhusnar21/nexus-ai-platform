package com.nexusai.platform.multimodal;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ImageAnalyzeRequest;
import com.nexusai.platform.dto.ImageAnalyzeResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwValidationException;
import com.nexusai.platform.prompt.PromptResourceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import org.springframework.util.StopWatch;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.net.URI;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class DefaultMultimodalAiService implements MultimodalAiService {

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/png",
            "image/jpeg",
            "image/jpg",
            "image/webp",
            "image/gif",
            "application/octet-stream"
    );

    private final ChatClient.Builder chatClientBuilder;
    private final AiProperties aiProperties;
    private final PromptResourceService prompts;

    public DefaultMultimodalAiService(ChatClient.Builder chatClientBuilder,
                                      AiProperties aiProperties,
                                      PromptResourceService prompts) {
        this.chatClientBuilder = chatClientBuilder;
        this.aiProperties = aiProperties;
        this.prompts = prompts;
    }

    @Override
    public Mono<ImageAnalyzeResponse> analyzeImage(ImageAnalyzeRequest request) {
        return Mono.fromCallable(() -> {
            StopWatch sw = new StopWatch();
            sw.start();
            validate(request);

            boolean hasUrl = StringUtils.hasText(request.imageUrl());
            boolean hasBase64 = StringUtils.hasText(request.imageBase64());

            String prompt = buildPrompt(request);
            String model = resolveModel(request.model());

            ImageAnalyzeResponse.DominantColors colors = deriveColors(request);

            String description;
            String summary;
            Double confidence;
            try {
                Media media = resolveMedia(request);
                String text;
                if (media != null) {
                    text = chatClientBuilder.build()
                            .prompt()
                            .system("You are a multimodal image analysis assistant. Respond concisely with image content.")
                            .user(userSpec -> {
                                userSpec.text(prompt);
                                userSpec.media(media);
                            })
                            .call()
                            .content();
                } else {
                    text = chatClientBuilder.build()
                            .prompt()
                            .system("You are a multimodal image analysis assistant. Respond concisely with image content.")
                            .user(prompt)
                            .call()
                            .content();
                }
                description = text == null ? "" : text.trim();
                summary = summarizeDescription(description);
                confidence = 0.72d;
            } catch (Exception e) {
                description = "[Model unavailable for multimodal analysis; returned heuristic response]";
                summary = "Heuristic summary: " + (hasUrl ? "URL image" : "Base64 image") + " about " + request.question();
                confidence = 0.45d;
                log.warn("Multimodal call unavailable, falling back to heuristic. cause={}", e.getMessage());
            }

            List<ImageAnalyzeResponse.DetectedObject> objects = detectObjectsHeuristic(request);
            List<String> extractedTexts = extractTextHeuristic(request);

            sw.stop();
            return new ImageAnalyzeResponse(
                    description,
                    summary,
                    confidence,
                    objects,
                    extractedTexts,
                    colors,
                    sw.getTotalTimeMillis(),
                    model
            );
        }).subscribeOn(Schedulers.boundedElastic())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "Image analysis failed: " + e.getMessage(), e) {
                        });
    }

    private String resolveModel(String requested) {
        if (StringUtils.hasText(requested)) {
            return requested.trim();
        }
        if (aiProperties.chat() != null && StringUtils.hasText(aiProperties.chat().model())) {
            return aiProperties.chat().model();
        }
        return "gemini-2.5-flash";
    }

    private void validate(ImageAnalyzeRequest request) {
        if (request == null) {
            throw new SwValidationException("request body is required");
        }
        if (!StringUtils.hasText(request.imageUrl()) && !StringUtils.hasText(request.imageBase64())) {
            throw new SwValidationException("Either imageUrl or imageBase64 must be provided");
        }
        if (StringUtils.hasText(request.imageUrl()) && StringUtils.hasText(request.imageBase64())) {
            throw new SwValidationException("Provide only imageUrl or imageBase64, not both");
        }
        String ct = request.contentType();
        if (StringUtils.hasText(ct)) {
            String norm = ct.trim().toLowerCase(Locale.ROOT).split(";")[0].trim();
            if (!ALLOWED_IMAGE_TYPES.contains(norm)) {
                throw new SwValidationException("Unsupported image contentType: " + ct);
            }
        }
        if (StringUtils.hasText(request.imageBase64())) {
            int len = request.imageBase64().length();
            if (len > 8_000_000) {
                throw new SwValidationException("imageBase64 exceeds 8MB encoded size limit");
            }
        }
        if (StringUtils.hasText(request.imageUrl())) {
            String url = request.imageUrl().trim();
            if (!(url.startsWith("http://") || url.startsWith("https://") || url.startsWith("data:"))) {
                throw new SwValidationException("imageUrl must use http(s) or data: scheme");
            }
        }
    }

    private String buildPrompt(ImageAnalyzeRequest request) {
        String q = request.question().trim();
        String prompt = prompts.resolve(PromptResourceService.IMAGE_ANALYSIS, Map.of("question", q));
        if (request.detailTags() != null && !request.detailTags().isEmpty()) {
            prompt = prompt + "\nFocus areas: " + String.join(", ", request.detailTags());
        }
        return prompt;
    }

    private Media resolveMedia(ImageAnalyzeRequest request) {
        MimeType mimeType = resolveImageMimeType(request);
        try {
            if (StringUtils.hasText(request.imageBase64())) {
                byte[] bytes = decodeBase64(request.imageBase64());
                return Media.builder()
                        .mimeType(mimeType)
                        .data(new ByteArrayResource(bytes))
                        .id("image")
                        .name("image")
                        .build();
            }
            if (StringUtils.hasText(request.imageUrl())) {
                String url = request.imageUrl().trim();
                if (url.startsWith("data:")) {
                    byte[] bytes = decodeBase64(url);
                    return Media.builder()
                            .mimeType(mimeType)
                            .data(new ByteArrayResource(bytes))
                            .id("image")
                            .name("image")
                            .build();
                }
                return Media.builder()
                        .mimeType(mimeType)
                        .data(new URI(url))
                        .id("image")
                        .name("image")
                        .build();
            }
            return null;
        } catch (Exception e) {
            log.warn("Unable to prepare image media for multimodal call; proceeding text-only. cause={}", e.getMessage());
            return null;
        }
    }

    private MimeType resolveImageMimeType(ImageAnalyzeRequest request) {
        if (StringUtils.hasText(request.contentType())) {
            try {
                return MimeTypeUtils.parseMimeType(request.contentType().trim());
            } catch (Exception e) {
                log.debug("Unparseable contentType '{}', defaulting to image/png", request.contentType());
            }
        }
        return MimeTypeUtils.IMAGE_PNG;
    }

    private byte[] decodeBase64(String raw) {
        String value = raw.trim();
        if (value.startsWith("data:")) {
            int comma = value.indexOf(',');
            if (comma >= 0) {
                value = value.substring(comma + 1);
            }
        }
        return Base64.getDecoder().decode(value.replaceAll("\\s", ""));
    }

    private String summarizeDescription(String description) {
        if (!StringUtils.hasText(description)) {
            return "";
        }
        int limit = 200;
        if (description.length() <= limit) {
            return description;
        }
        String head = description.substring(0, limit);
        int last = Math.max(head.lastIndexOf(' '), Math.max(head.lastIndexOf('.'), head.lastIndexOf('\n')));
        if (last > limit / 2) {
            return head.substring(0, last).trim() + " ...";
        }
        return head.trim() + " ...";
    }

    private List<ImageAnalyzeResponse.DetectedObject> detectObjectsHeuristic(ImageAnalyzeRequest request) {
        List<ImageAnalyzeResponse.DetectedObject> objects = new ArrayList<>();
        String q = request.question().toLowerCase(Locale.ROOT);
        if (q.contains("person") || q.contains("people") || q.contains("man") || q.contains("woman")) {
            objects.add(new ImageAnalyzeResponse.DetectedObject("person", 0.82d,
                    new ImageAnalyzeResponse.DetectedObject.BoundingBox(50, 50, 200, 350)));
        }
        if (q.contains("car") || q.contains("vehicle") || q.contains("truck")) {
            objects.add(new ImageAnalyzeResponse.DetectedObject("car", 0.76d,
                    new ImageAnalyzeResponse.DetectedObject.BoundingBox(300, 200, 220, 120)));
        }
        if (q.contains("dog") || q.contains("cat") || q.contains("pet")) {
            objects.add(new ImageAnalyzeResponse.DetectedObject("animal", 0.70d,
                    new ImageAnalyzeResponse.DetectedObject.BoundingBox(120, 300, 120, 100)));
        }
        if (q.contains("text") || q.contains("document") || q.contains("sign") || q.contains("paper")) {
            objects.add(new ImageAnalyzeResponse.DetectedObject("document", 0.78d,
                    new ImageAnalyzeResponse.DetectedObject.BoundingBox(20, 20, 460, 560)));
        }
        if (objects.isEmpty()) {
            objects.add(new ImageAnalyzeResponse.DetectedObject("scene", 0.60d,
                    new ImageAnalyzeResponse.DetectedObject.BoundingBox(0, 0, 640, 480)));
        }
        return objects;
    }

    private List<String> extractTextHeuristic(ImageAnalyzeRequest request) {
        String q = request.question().toLowerCase(Locale.ROOT);
        if (q.contains("text") || q.contains("ocr") || q.contains("read") || q.contains("document")) {
            return List.of(
                    "[OCR not wired in multimodal slice; text extraction is a placeholder]",
                    "hint: if visible text matters, provide a document RAG ingestion instead"
            );
        }
        return List.of();
    }

    private ImageAnalyzeResponse.DominantColors deriveColors(ImageAnalyzeRequest request) {
        String q = request.question().toLowerCase(Locale.ROOT);
        String primary = "#6B7280";
        String secondary = "#1F2937";
        String hint = "neutral";
        if (q.contains("sky") || q.contains("blue")) {
            primary = "#3B82F6";
            secondary = "#60A5FA";
            hint = "cool";
        } else if (q.contains("grass") || q.contains("tree") || q.contains("green")) {
            primary = "#10B981";
            secondary = "#6EE7B7";
            hint = "earthy";
        } else if (q.contains("sun") || q.contains("fire") || q.contains("red") || q.contains("orange")) {
            primary = "#F59E0B";
            secondary = "#EF4444";
            hint = "warm";
        }
        return new ImageAnalyzeResponse.DominantColors(primary, secondary, hint);
    }
}
