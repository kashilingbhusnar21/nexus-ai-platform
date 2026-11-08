package com.nexusai.platform.multimodal;

import com.nexusai.platform.dto.ImageAnalyzeRequest;
import com.nexusai.platform.dto.ImageAnalyzeResponse;
import reactor.core.publisher.Mono;

public interface MultimodalAiService {

    Mono<ImageAnalyzeResponse> analyzeImage(ImageAnalyzeRequest request);
}
