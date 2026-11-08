# Multimodal AI — Feature Documentation

## Overview & Requirements

Multimodal AI lets the platform analyse an image together with a text question and return a
structured description. The image may be supplied either as an `http(s)`/`data:` URL or as a Base64
payload; it is sent to the Spring AI `ChatClient` as a `Media` attachment alongside the text prompt.

Requirements satisfied (project specification):

- §30 Multimodal AI — an image + text question endpoint (`POST /api/v1/ai/image-analyze`) for
  models that support multimodal input, with the model/provider configuration isolated.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/controller/MultimodalController.java` | Thin REST layer mapping `POST /api/v1/ai/image-analyze`; validates the body and delegates. |
| `src/main/java/com/nexusai/platform/multimodal/MultimodalAiService.java` | Service interface (`Mono<ImageAnalyzeResponse> analyzeImage(ImageAnalyzeRequest)`). |
| `src/main/java/com/nexusai/platform/multimodal/DefaultMultimodalAiService.java` | Validation, image→`Media` resolution, model call with heuristic fallback, and post-processing. |
| `src/main/java/com/nexusai/platform/dto/ImageAnalyzeRequest.java` | Validated request record. |
| `src/main/java/com/nexusai/platform/dto/ImageAnalyzeResponse.java` | Response record with nested `DetectedObject`, `BoundingBox`, `DominantColors`. |

### Flow

```mermaid
sequenceDiagram
    participant C as Client
    participant Ctrl as MultimodalController
    participant Svc as DefaultMultimodalAiService
    participant CC as ChatClient (Gemini)
    C->>Ctrl: POST /api/v1/ai/image-analyze
    Ctrl->>Svc: analyzeImage(request)
    Svc->>Svc: validate(request)  (exactly one source, type/scheme/size)
    Svc->>Svc: resolveMedia(request) -> Media (base64 | URL | data:)
    Svc->>CC: prompt().system(...).user(text + media).call()
    CC-->>Svc: description text
    Svc->>Svc: summarizeDescription + heuristics (objects/text/colors)
    Svc-->>Ctrl: ImageAnalyzeResponse
    Ctrl-->>C: 200 OK (JSON)
```

Key behaviours in `DefaultMultimodalAiService.analyzeImage`:

1. Runs on `Schedulers.boundedElastic()` (blocking model call off the event loop).
2. `validate(...)` enforces:
   - exactly one of `imageUrl` / `imageBase64` (neither → error; both → error);
   - an optional `contentType` within an allowlist
     (`image/png`, `image/jpeg`, `image/jpg`, `image/webp`, `image/gif`, `application/octet-stream`);
   - `imageBase64` encoded length ≤ 8 000 000 characters;
   - `imageUrl` scheme is `http://`, `https://` or `data:`.
3. `resolveMedia(...)` builds a Spring AI `Media` from the Base64 bytes, a `data:` URL, or a remote
   `URI`. If media preparation fails it logs a warning and proceeds **text-only**.
4. On a model failure the service degrades gracefully to a heuristic response
   (`confidence = 0.45`) instead of failing the request; on success `confidence = 0.72` is returned.
5. Detected objects, extracted text and dominant colors are derived **heuristically** from keywords
   in the question (there is no real object-detection/OCR engine wired in; text extraction is an
   explicit placeholder). Any model failure is mapped to `LLM_FAILURE` only if it is not already a
   domain exception — but because the model call is wrapped in try/catch, the heuristic path is used
   instead.

> Note: a `src/main/resources/prompts/image-analysis.st` template exists, but the service currently
> builds its prompt **inline** in `buildPrompt(...)` rather than resolving that template.

## API Specification

All `/api/v1/**` paths are `authenticated()` in
`src/main/java/com/nexusai/platform/security/SecurityConfig.java`.

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/ai/image-analyze` | Authenticated | Analyse an image with a text question and return a structured description. |

Request (`ImageAnalyzeRequest`):

```json
{
  "question": "Describe the contents of this image.",
  "imageUrl": "https://example.com/photo.png",
  "imageBase64": null,
  "contentType": "image/png",
  "model": "gemini-2.5-flash",
  "detailTags": ["objects", "colors", "text"]
}
```

Field rules: `question` required, max 5 000; `imageUrl` max 255 and must use `http(s)`/`data:`;
`imageBase64` max 8 000 000 (encoded); `contentType` max 120 and must be in the allowlist if set;
`model` max 80; `detailTags` optional focus areas. Exactly one of `imageUrl`/`imageBase64` must be
present.

Response (`ImageAnalyzeResponse`):

```json
{
  "description": "A person standing next to a car on a city street.",
  "summary": "A person standing next to a car on a city street.",
  "confidence": 0.72,
  "detectedObjects": [
    { "label": "person", "confidence": 0.82, "bbox": { "x": 50, "y": 50, "width": 200, "height": 350 } }
  ],
  "extractedTexts": [],
  "dominantColors": { "primaryHex": "#6B7280", "secondaryHex": "#1F2937", "paletteHint": "neutral" },
  "latencyMs": 910,
  "model": "gemini-2.5-flash"
}
```

## Configuration

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `ai.chat.model` | `AI_CHAT_MODEL` | *(empty)* | Model reported in the response when the request omits `model` (code fallback: `gemini-2.0-flash`). |
| `spring.ai.google.genai.api-key` | `SPRING_AI_GOOGLE_GENAI_API_KEY` | *(empty)* | Provider API key used by the multimodal call. |
| `spring.ai.google.genai.chat.options.model` | `SPRING_AI_GOOGLE_GENAI_CHAT_MODEL` | `gemini-2.5-flash` | Underlying model used by the `ChatClient`. |

Rate limiting: `/api/v1/ai/image-analyze` is mapped to the `MULTIMODAL` bucket by
`src/main/java/com/nexusai/platform/rate_limit/RateLimitWebFilter.java`, which has no dedicated limit
property and therefore falls back to `rate-limit.defaults-requests-per-minute`.

## Dependencies

From `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.ai:spring-ai-starter-model-google-genai` | Provides `ChatClient.Builder` and a multimodal-capable Gemini model. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `Mono`-returning controller. |
| `org.springframework.boot:spring-boot-starter-validation` | Bean Validation on `ImageAnalyzeRequest`. |
| `org.springframework.boot:spring-boot-starter-security` | Protects `/api/v1/**`. |

The `Media` type used for the image attachment comes from the Spring AI commons module pulled in
transitively by the model starter.

## Usage

Analyse an image by URL:

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/image-analyze \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"Describe the contents of this image.","imageUrl":"https://example.com/photo.png","contentType":"image/png","detailTags":["objects","colors"]}'
```

Analyse an inline Base64 image:

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/image-analyze \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"Is there any text?","imageBase64":"iVBORw0KGgoAAA...","contentType":"image/png"}'
```

Common failures: providing both sources or neither → `400 VALIDATION_ERROR`; an unsupported
`contentType` → `400`; an `ftp://` (non http/data) URL → `400`.

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/multimodal/DefaultMultimodalAiServiceTest.java` | Validation paths: null request rejected; neither image source rejected; both sources rejected; unsupported `contentType` rejected; non http(s)/`data:` scheme rejected — all assert `SwValidationException`. The `ChatClient.Builder` is mocked so no real LLM call is made. |

## Related

- Learning doc: `[docs/learning/11-multimodal.md](../../learning/11-multimodal.md)`
- Rate limiting of `/api/v1/ai/image-analyze`: `[docs/features/rate-limiting/README.md](../rate-limiting/README.md)`
- Resilience of AI calls: `[docs/features/resilience/README.md](../resilience/README.md)`
