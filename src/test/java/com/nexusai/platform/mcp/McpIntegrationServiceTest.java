package com.nexusai.platform.mcp;

import com.nexusai.platform.config.McpProperties;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class McpIntegrationServiceTest {

    private McpToolRegistry tools;
    private McpResourceRegistry resources;
    private McpPromptRegistry prompts;

    @BeforeEach
    void setup() {
        tools = new McpToolRegistry();
        resources = new McpResourceRegistry();
        prompts = new McpPromptRegistry();
    }

    @Test
    @DisplayName("declared servers without a live client are reported as REGISTERED")
    void declaredServerWithoutClientIsRegistered() {
        McpProperties props = new McpProperties(List.of(
                new McpProperties.Server("demo-server", "http://localhost:8081", 5000L)));

        McpIntegrationService.McpServerDiscoverySummary summary = service(props, List.of()).discovery();

        assertEquals(1, summary.servers().size());
        McpIntegrationService.McpServerStatus status = summary.servers().get(0);
        assertEquals("demo-server", status.name());
        assertEquals("REGISTERED", status.status());
        assertEquals(0, status.toolCount());
        assertFalse(summary.tools().isEmpty(), "local self tools should still be listed");
    }

    @Test
    @DisplayName("a matching live client is reported as CONNECTED with live capability counts")
    void liveClientIsConnected() {
        McpProperties props = new McpProperties(List.of(
                new McpProperties.Server("demo-server", "http://localhost:8081", 5000L)));
        McpSyncClient client = liveClient("demo-server",
                List.of(tool("t1"), tool("t2")),
                List.of(resource("res://a"), resource("res://b"), resource("res://c")),
                List.of(prompt("p1")));

        McpIntegrationService.McpServerStatus status = service(props, List.of(client)).discovery().servers().get(0);

        assertEquals("CONNECTED", status.status());
        assertEquals(2, status.toolCount());
        assertEquals(3, status.resourceCount());
        assertEquals(1, status.promptCount());
    }

    @Test
    @DisplayName("a live client that fails during discovery is reported as ERROR")
    void failingLiveClientIsError() {
        McpProperties props = new McpProperties(List.of(
                new McpProperties.Server("demo-server", "http://localhost:8081", null)));
        McpSyncClient client = mock(McpSyncClient.class);
        when(client.getClientInfo()).thenReturn(info("demo-server"));
        when(client.listTools()).thenThrow(new IllegalStateException("connection reset"));

        McpIntegrationService.McpServerStatus status = service(props, List.of(client)).discovery().servers().get(0);

        assertEquals("ERROR", status.status());
        assertTrue(status.note().contains("connection reset"), "note should surface the failure: " + status.note());
    }

    @Test
    @DisplayName("live clients that are not declared are still included as CONNECTED")
    void undeclaredLiveClientIncluded() {
        McpProperties props = new McpProperties(List.of());
        McpSyncClient client = liveClient("external-x", List.of(tool("t1")), List.of(), List.of());

        List<McpIntegrationService.McpServerStatus> servers =
                service(props, List.of(client)).discovery().servers();

        assertEquals(1, servers.size());
        assertEquals("external-x", servers.get(0).name());
        assertEquals("CONNECTED", servers.get(0).status());
    }

    @Test
    @DisplayName("no declared servers and no live clients yields an empty server list")
    void noServersConfigured() {
        McpIntegrationService.McpServerDiscoverySummary summary =
                service(new McpProperties(List.of()), List.of()).discovery();

        assertTrue(summary.servers().isEmpty());
        assertFalse(summary.tools().isEmpty());
        assertFalse(summary.resources().isEmpty());
        assertFalse(summary.prompts().isEmpty());
    }

    private McpIntegrationService service(McpProperties props, List<McpSyncClient> liveClients) {
        return new McpIntegrationService(props, clientProvider(liveClients), tools, resources, prompts);
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<List<McpSyncClient>> clientProvider(List<McpSyncClient> liveClients) {
        ObjectProvider<List<McpSyncClient>> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(liveClients);
        return provider;
    }

    @SuppressWarnings("deprecation")
    private static McpSchema.Implementation info(String connectionName) {
        return new McpSchema.Implementation(
                "nexus-ai-platform - " + connectionName, connectionName, "0.1.0");
    }

    private static McpSyncClient liveClient(String connectionName,
                                            List<McpSchema.Tool> toolList,
                                            List<McpSchema.Resource> resourceList,
                                            List<McpSchema.Prompt> promptList) {
        McpSyncClient client = mock(McpSyncClient.class);
        when(client.getClientInfo()).thenReturn(info(connectionName));
        when(client.listTools()).thenReturn(new McpSchema.ListToolsResult(toolList, null, null));
        when(client.listResources()).thenReturn(new McpSchema.ListResourcesResult(resourceList, null, null));
        when(client.listPrompts()).thenReturn(new McpSchema.ListPromptsResult(promptList, null, null));
        return client;
    }

    private static McpSchema.Tool tool(String name) {
        return new McpSchema.Tool(name, name, "desc", Map.of(), null, null, null, null);
    }

    private static McpSchema.Resource resource(String uri) {
        return new McpSchema.Resource(uri, uri, null, null, "text/plain", null, null, null, null);
    }

    private static McpSchema.Prompt prompt(String name) {
        return new McpSchema.Prompt(name, null, null, null, null, null);
    }
}
