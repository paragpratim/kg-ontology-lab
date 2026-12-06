package org.fusadora.codegraph.mcp;

import java.time.Duration;

import io.modelcontextprotocol.spec.McpServerTransportProvider;
import org.springframework.boot.web.context.WebServerGracefulShutdownLifecycle;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
class McpShutdownLifecycle implements SmartLifecycle {
    private final McpServerTransportProvider transport;
    private volatile boolean running;

    McpShutdownLifecycle(McpServerTransportProvider transport) {
        this.transport = transport;
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        try {
            transport.closeGracefully().block(Duration.ofSeconds(5));
        } finally {
            running = false;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        // Complete SSE requests before Tomcat waits for active requests to drain.
        return WebServerGracefulShutdownLifecycle.SMART_LIFECYCLE_PHASE + 1;
    }
}
