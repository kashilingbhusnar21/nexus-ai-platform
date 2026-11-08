package com.nexusai.platform.mcp;

import com.nexusai.platform.config.McpProperties;
import com.nexusai.platform.exception.SwValidationException;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class McpIntegrationService {

    private static final long DEFAULT_TIMEOUT_MS = 20_000L;

    private final McpProperties mcpProperties;
    private final ObjectProvider<List<McpSyncClient>> syncClients;
    private final McpToolRegistry tools;
    private final McpResourceRegistry resources;
    private final McpPromptRegistry prompts;

    public McpIntegrationService(McpProperties mcpProperties,
                                 ObjectProvider<List<McpSyncClient>> syncClients,
                                 McpToolRegistry tools,
                                 McpResourceRegistry resources,
                                 McpPromptRegistry prompts) {
        this.mcpProperties = mcpProperties;
        this.syncClients = syncClients;
        this.tools = tools;
        this.resources = resources;
        this.prompts = prompts;
    }

    /**
     * Builds the discovery view for the platform.
     * <p>
     * Declared external servers ({@code mcp.servers}) are merged with the live clients
     * auto-configured from {@code spring.ai.mcp.client.streamable-http.connections}. When
     * a live client exists for a declared server, MCP tools/resources/prompts are queried
     * over the wire; otherwise the server is reported as {@code REGISTERED} (no live
     * client). Client-side failures are reported as {@code ERROR} rather than propagated.
     * @return discovery summary including local self-exposed capabilities and remote
     * server status
     */
    public McpServerDiscoverySummary discovery() {
        Map<String, McpSyncClient> live = liveClientsByName();
        List<McpServerStatus> serverStatuses = new ArrayList<>();
        Set<String> reported = new LinkedHashSet<>();

        List<McpProperties.Server> configured = mcpProperties.servers() != null
                ? mcpProperties.servers()
                : List.of();
        for (McpProperties.Server s : configured) {
            reported.add(s.name());
            McpSyncClient client = live.get(s.name());
            serverStatuses.add(client != null
                    ? connected(s.name(), s.url(), s.timeoutMs(), client)
                    : registered(s));
        }
        for (Map.Entry<String, McpSyncClient> entry : live.entrySet()) {
            if (!reported.contains(entry.getKey())) {
                serverStatuses.add(connected(entry.getKey(), null, null, entry.getValue()));
            }
        }

        return new McpServerDiscoverySummary(
                serverStatuses,
                tools.list().stream().map(McpToolRegistry.ToolSpec::name).toList(),
                resources.list().stream().map(McpResourceRegistry.ResourceSpec::uriTemplate).toList(),
                prompts.list().stream().map(McpPromptRegistry.PromptSpec::name).toList(),
                Instant.now()
        );
    }

    public List<McpToolRegistry.ToolSpec> listTools() {
        return tools.list();
    }

    public Mono<Map<String, Object>> invokeTool(String toolName, Map<String, String> args,
                                                 String serverNullable) {
        if (!StringUtils.hasText(toolName)) {
            return Mono.error(new SwValidationException("toolName is required"));
        }
        if (!tools.exists(toolName)) {
            return Mono.error(new SwValidationException("Unknown tool: " + toolName));
        }
        log.debug("Invoking MCP tool {} (serverHint={})", toolName, serverNullable);
        return tools.invoke(toolName, args != null ? args : Map.of())
                .subscribeOn(Schedulers.boundedElastic())
                .map(result -> {
                    Map<String, Object> envelope = new LinkedHashMap<>();
                    envelope.put("tool", toolName);
                    envelope.put("server", serverNullable);
                    envelope.put("result", result);
                    envelope.put("invokedAt", Instant.now().toString());
                    return envelope;
                });
    }

    public List<McpResourceRegistry.ResourceSpec> listResources() {
        return resources.list();
    }

    public Object resolveResource(String uriTemplate, Map<String, String> params) {
        if (!StringUtils.hasText(uriTemplate)) {
            throw new SwValidationException("uriTemplate is required");
        }
        return resources.resolve(uriTemplate, params);
    }

    public List<McpPromptRegistry.PromptSpec> listPrompts() {
        return prompts.list();
    }

    public String resolvePrompt(String name, Map<String, String> variables) {
        if (!StringUtils.hasText(name)) {
            throw new SwValidationException("prompt name is required");
        }
        return prompts.resolve(name, variables);
    }

    private Map<String, McpSyncClient> liveClientsByName() {
        Map<String, McpSyncClient> byName = new LinkedHashMap<>();
        List<McpSyncClient> clients;
        try {
            clients = syncClients.getIfAvailable();
        } catch (RuntimeException e) {
            log.warn("MCP sync clients are not available: {}", e.getMessage());
            return byName;
        }
        if (clients == null) {
            return byName;
        }
        for (McpSyncClient client : clients) {
            String name = clientName(client);
            if (StringUtils.hasText(name)) {
                byName.putIfAbsent(name, client);
            }
        }
        return byName;
    }

    private String clientName(McpSyncClient client) {
        McpSchema.Implementation info = client.getClientInfo();
        if (info == null) {
            return null;
        }
        return StringUtils.hasText(info.title()) ? info.title() : info.name();
    }

    private McpServerStatus connected(String name, String url, Long timeoutMs, McpSyncClient client) {
        long timeout = timeoutMs != null ? timeoutMs : DEFAULT_TIMEOUT_MS;
        try {
            McpSchema.ListToolsResult toolList = client.listTools();
            McpSchema.ListResourcesResult resourceList = client.listResources();
            McpSchema.ListPromptsResult promptList = client.listPrompts();
            return new McpServerStatus(
                    name,
                    url,
                    timeout,
                    "CONNECTED",
                    "Live MCP client connected.",
                    toolList != null ? toolList.tools().size() : 0,
                    resourceList != null ? resourceList.resources().size() : 0,
                    promptList != null ? promptList.prompts().size() : 0
            );
        } catch (RuntimeException e) {
            log.warn("MCP discovery failed for server {}: {}", name, e.getMessage());
            return new McpServerStatus(name, url, timeout, "ERROR",
                    "Discovery failed: " + e.getMessage(), 0, 0, 0);
        }
    }

    private McpServerStatus registered(McpProperties.Server server) {
        return new McpServerStatus(
                server.name(),
                server.url(),
                server.timeoutMs() != null ? server.timeoutMs() : 5_000L,
                "REGISTERED",
                "Declared in mcp.servers; no live MCP client connected "
                        + "(configure spring.ai.mcp.client.streamable-http.connections).",
                0, 0, 0
        );
    }

    public record McpServerStatus(String name, String url, Long timeoutMs, String status, String note,
                                  int toolCount, int resourceCount, int promptCount) {
    }

    public record McpServerDiscoverySummary(
            List<McpServerStatus> servers,
            List<String> tools,
            List<String> resources,
            List<String> prompts,
            Instant observedAt
    ) {
    }
}
