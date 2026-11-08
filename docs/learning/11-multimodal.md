# Multimodal AI

Multimodal AI lets a model accept more than text — here, an image plus a text question — and return
a description. Spring AI models this with the `Media` abstraction: you attach one or more media
objects to a user prompt, and the multimodal model reasons over both the text and the media.

Full details: `[docs/features/multimodal/README.md](../../features/multimodal/README.md)`.

## Concepts

| Concept | Meaning | This project |
|---------|---------|--------------|
| Media | A binary/content attachment (image bytes, `data:` payload or remote URI) with a MIME type. | Built by `DefaultMultimodalAiService.resolveMedia(...)`. |
| Image source | Where the pixels come from. | Base64 payload, `http(s)` URL, or `data:` URL. |
| Structured result | Machine-readable output beyond plain text. | `ImageAnalyzeResponse` (description, objects, texts, colors). |
| Graceful fallback | Use a heuristic result when the model is unavailable. | Keyword-derived heuristics with `confidence = 0.45`. |

## How it works in this codebase

`src/main/java/com/nexusai/platform/controller/MultimodalController.java` maps
`POST /api/v1/ai/image-analyze` to `MultimodalAiService`, implemented by
`src/main/java/com/nexusai/platform/multimodal/DefaultMultimodalAiService.java`. The service:

1. Validates the request (exactly one image source; allowlisted `contentType`; `http(s)`/`data:`
   scheme; Base64 length cap).
2. Builds a Spring AI `Media` from the Base64 bytes, a `data:` payload, or a remote `URI`.
3. Calls the `ChatClient` with `.user(spec -> { spec.text(prompt); spec.media(media); })`.
4. Post-processes: truncates the description into a `summary` and derives objects/text/colors
   heuristically, returning a structured `ImageAnalyzeResponse`.
5. Falls back to a heuristic response (no exception) if the model call fails.

```mermaid
sequenceDiagram
    participant Client
    participant Controller
    participant Service
    participant Gemini as ChatClient
    Client->>Controller: POST /api/v1/ai/image-analyze
    Controller->>Service: analyzeImage(request)
    Service->>Service: validate + resolveMedia
    Service->>Gemini: prompt.text(prompt).media(media).call()
    Gemini-->>Service: description
    Service-->>Client: ImageAnalyzeResponse
```

## A short example

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/image-analyze \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"Describe the contents of this image.","imageUrl":"https://example.com/photo.png","contentType":"image/png"}'
```

```json
{
  "description": "A person standing next to a car on a city street.",
  "confidence": 0.72,
  "detectedObjects": [{ "label": "person", "confidence": 0.82, "bbox": { "x": 50, "y": 50, "width": 200, "height": 350 } }],
  "dominantColors": { "primaryHex": "#6B7280", "secondaryHex": "#1F2937", "paletteHint": "neutral" },
  "latencyMs": 910,
  "model": "gemini-2.5-flash"
}
```

## Common pitfalls

- **Exactly one of `imageUrl` / `imageBase64`.** Supplying both, or neither, is a `400`.
- **Content type matters.** Only `image/png`, `image/jpeg`, `image/jpg`, `image/webp`, `image/gif`
  and `application/octet-stream` are accepted; otherwise the request is rejected.
- **URL scheme is restricted.** Only `http://`, `https://` and `data:` are allowed — an `ftp://` URL
  is rejected.
- **Payload size.** `imageBase64` is capped at ~8 MB encoded.
- **Heuristics, not real detection.** Object/text/color fields are derived from question keywords;
  text extraction is an explicit placeholder. Do not present them as true computer-vision output.
- **The template is not used yet.** A `prompts/image-analysis.st` file exists, but the service builds
  its prompt inline; if you introduce the template, keep the code and file in sync.
