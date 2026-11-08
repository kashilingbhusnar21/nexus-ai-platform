package com.nexusai.platform.dto;

import java.util.List;

public record ImageAnalyzeResponse(
        String description,
        String summary,
        Double confidence,
        List<DetectedObject> detectedObjects,
        List<String> extractedTexts,
        DominantColors dominantColors,
        Long latencyMs,
        String model
) {

    public record DetectedObject(
            String label,
            Double confidence,
            BoundingBox bbox
    ) {
        public record BoundingBox(
                Integer x,
                Integer y,
                Integer width,
                Integer height
        ) {
        }
    }

    public record DominantColors(
            String primaryHex,
            String secondaryHex,
            String paletteHint
    ) {
    }
}
