package org.fusadora.codegraph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

class HealthCheckTest {
    @Test
    void resolvesConfigurableProbeUrl() {
        assertThat(HealthCheck.probeUri(Map.of()).toString()).isEqualTo("http://127.0.0.1:8080/v3/api-docs");
        assertThat(HealthCheck.probeUri(Map.of("SERVER_PORT", "9090")).toString())
                .isEqualTo("http://127.0.0.1:9090/v3/api-docs");
        assertThat(HealthCheck.probeUri(Map.of("SERVER_PORT", "9090", "HEALTHCHECK_URL", "https://service:9443/health")).toString())
                .isEqualTo("https://service:9443/health");
    }

    @Test
    void reportsHttpFailures() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/healthy", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.createContext("/unhealthy", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            HealthCheck.check(URI.create(base + "/healthy"));
            assertThatThrownBy(() -> HealthCheck.check(URI.create(base + "/unhealthy")))
                    .isInstanceOf(IOException.class).hasMessageContaining("503");
        } finally {
            server.stop(0);
        }
    }
}
