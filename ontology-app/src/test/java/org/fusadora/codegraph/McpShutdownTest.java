package org.fusadora.codegraph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import org.fusadora.codegraph.mcp.McpSseConnection;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

class McpShutdownTest {
    @Test
    void closesWebServerPromptlyWithActiveSseSession() {
        var context = (ServletWebServerApplicationContext) new SpringApplicationBuilder(CodegraphApplication.class)
                .run("--server.port=0", "--spring.main.banner-mode=off");
        try (var connection = new McpSseConnection("http://127.0.0.1:" + context.getWebServer().getPort())) {
            connection.client().initialize();
            assertThat(connection.client().listTools().tools()).isNotEmpty();
            assertTimeout(Duration.ofSeconds(10), context::close);
            assertThat(context.isActive()).isFalse();
        } finally {
            if (context.isActive()) {
                context.close();
            }
        }
    }
}
