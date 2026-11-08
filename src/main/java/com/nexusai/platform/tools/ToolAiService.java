package com.nexusai.platform.tools;

import com.nexusai.platform.dto.ToolChatRequest;
import com.nexusai.platform.dto.ToolChatResponse;
import reactor.core.publisher.Mono;

public interface ToolAiService {

    Mono<ToolChatResponse> chatWithTools(ToolChatRequest request);
}
