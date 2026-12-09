package org.fusadora.codegraph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.spec.McpSchema;
import org.fusadora.codegraph.graph.FusekiStore;
import org.fusadora.codegraph.mcp.McpSseConnection;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpProtocolTest {
    @LocalServerPort int port;
    @MockitoBean FusekiStore store;

    @Test
    void discoversAndInvokesToolOverSse() {
        when(store.listTypes(5)).thenReturn(List.of(new FusekiStore.TypeResult("urn:repo", "example.Worker", "Class")));
        when(store.countRepositoryTypes("urn:repo")).thenReturn(new FusekiStore.TypeCounts(25, 2, 1, 28));
        try (var connection = new McpSseConnection("http://127.0.0.1:" + port)) {
            var client = connection.client();
            client.initialize();
            assertThat(client.listTools().tools()).extracting(McpSchema.Tool::name)
                    .contains("listJavaTypes", "countRepositoryTypes");
            var result = client.callTool(new McpSchema.CallToolRequest("listJavaTypes", Map.of("limit", 5)));
            assertThat(result.isError()).isFalse();
            assertThat(result.content().toString()).contains("example.Worker", "urn:repo");
            var counts = client.callTool(new McpSchema.CallToolRequest("countRepositoryTypes", Map.of("graph", "urn:repo")));
            assertThat(counts.isError()).isFalse();
            assertThat(counts.content().toString()).contains("25", "28");
        }
    }
}
