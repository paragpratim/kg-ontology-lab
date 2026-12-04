package org.fusadora.codegraph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.fusadora.codegraph.graph.FusekiStore;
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
        var transport = HttpClientSseClientTransport.builder("http://127.0.0.1:" + port).build();
        try (var client = McpClient.sync(transport).build()) {
            client.initialize();
            assertThat(client.listTools().tools()).extracting(McpSchema.Tool::name).contains("listJavaTypes");
            var result = client.callTool(new McpSchema.CallToolRequest("listJavaTypes", Map.of("limit", 5)));
            assertThat(result.isError()).isFalse();
            assertThat(result.content().toString()).contains("example.Worker", "urn:repo");
        }
    }
}
