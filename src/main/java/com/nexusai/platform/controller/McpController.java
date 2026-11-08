package com.nexusai.platform.controller;

import com.nexusai.platform.exception.SwValidationException;
import com.nexusai.platform.mcp.McpIntegrationService;
import com.nexusai.platform.mcp.McpPromptRegistry;
import com.nexusai.platform.mcp.McpResourceRegistry;
import com.nexusai.platform.mcp.McpToolRegistry;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/mcp")
@RequiredArgsConstructor
public class McpController {

    private final McpIntegrationService mcp;

    @GetMapping(value = "/discovery", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<McpIntegrationService.McpServerDiscoverySummary>> discovery() {
        return Mono.fromCallable(mcp::discovery)
                .subscribeOn(Schedulers.boundedElastic())
                .map(ResponseEntity::ok);
    }

    @GetMapping(value = "/tools", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<List<McpToolRegistry.ToolSpec>>> listTools() {
        return Mono.just(ResponseEntity.ok(mcp.listTools()));
    }

    @PostMapping(value = "/tools/{toolName}/invoke", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Map<String, Object>>> invokeTool(
            @PathVariable String toolName,
            @RequestBody(required = false) Map<String, String> args,
            @RequestParam(value = "server", required = false) String server) {
        return mcp.invokeTool(toolName, args, server).map(ResponseEntity::ok);
    }

    @GetMapping(value = "/resources", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<List<McpResourceRegistry.ResourceSpec>>> listResources() {
        return Mono.just(ResponseEntity.ok(mcp.listResources()));
    }

    @PostMapping(value = "/resources/resolve", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Object>> resolveResource(@RequestBody @Valid ResourceResolveRequest request) {
        return Mono.fromCallable(() -> ResponseEntity.ok(mcp.resolveResource(request.uriTemplate(), request.params())));
    }

    @GetMapping(value = "/prompts", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<List<McpPromptRegistry.PromptSpec>>> listPrompts() {
        return Mono.just(ResponseEntity.ok(mcp.listPrompts()));
    }

    @PostMapping(value = "/prompts/resolve", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<String>> resolvePrompt(@RequestBody @Valid PromptResolveRequest request) {
        String rendered = mcp.resolvePrompt(request.name(), request.variables());
        if (rendered == null) {
            throw new SwValidationException("prompt resolved to null");
        }
        return Mono.just(ResponseEntity.ok(rendered));
    }

    public record ResourceResolveRequest(
            @NotBlank(message = "uriTemplate is required")
            @Size(max = 255, message = "uriTemplate must not exceed 255 characters")
            String uriTemplate,
            Map<String, String> params
    ) {
    }

    public record PromptResolveRequest(
            @NotBlank(message = "name is required")
            @Size(max = 100, message = "name must not exceed 100 characters")
            String name,
            Map<String, String> variables
    ) {
    }
}
