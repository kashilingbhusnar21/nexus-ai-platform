package com.nexusai.platform.dto;

import com.nexusai.platform.structured.SummarizationMode;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SummarizeResponse(
        String summary,
        SummarizationMode mode,
        List<String> bullets,
        Executive executiveSummary,
        Long latencyMs,
        Integer originalLength,
        Integer summaryLength
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Executive(
            String context,
            String keyFindings,
            String recommendations,
            String decisionRequired
    ) {}
}
