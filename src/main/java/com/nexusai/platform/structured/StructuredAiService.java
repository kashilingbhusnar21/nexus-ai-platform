package com.nexusai.platform.structured;

import com.nexusai.platform.dto.ClassifyRequest;
import com.nexusai.platform.dto.ClassifyResponse;
import com.nexusai.platform.dto.ExtractRequest;
import com.nexusai.platform.dto.ExtractResponse;
import com.nexusai.platform.dto.SummarizeRequest;
import com.nexusai.platform.dto.SummarizeResponse;
import reactor.core.publisher.Mono;

public interface StructuredAiService {

    Mono<ExtractResponse> extract(ExtractRequest request);

    Mono<SummarizeResponse> summarize(SummarizeRequest request);

    Mono<ClassifyResponse> classify(ClassifyRequest request);
}
