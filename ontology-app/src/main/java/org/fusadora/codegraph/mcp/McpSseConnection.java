package org.fusadora.codegraph.mcp;

import java.net.Authenticator;
import java.net.CookieHandler;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;

public final class McpSseConnection implements AutoCloseable {
    private final HttpClient http;
    private final McpSyncClient client;

    public McpSseConnection(String baseUrl) {
        var builder = new OwnedHttpClientBuilder();
        var transport = HttpClientSseClientTransport.builder(baseUrl).clientBuilder(builder).build();
        this.http = builder.http;
        this.client = McpClient.sync(transport)
                .initializationTimeout(Duration.ofSeconds(15)).requestTimeout(Duration.ofSeconds(30)).build();
    }

    public McpSyncClient client() {
        return client;
    }

    @Override
    public void close() {
        try {
            client.close();
        } finally {
            // MCP SDK 0.10 closes the session but does not cancel its SSE HTTP stream.
            http.shutdownNow();
        }
    }

    private static final class OwnedHttpClientBuilder implements HttpClient.Builder {
        private final HttpClient.Builder delegate = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10));
        private HttpClient http;

        @Override public HttpClient.Builder cookieHandler(CookieHandler handler) { delegate.cookieHandler(handler); return this; }
        @Override public HttpClient.Builder connectTimeout(Duration timeout) { delegate.connectTimeout(timeout); return this; }
        @Override public HttpClient.Builder sslContext(SSLContext context) { delegate.sslContext(context); return this; }
        @Override public HttpClient.Builder sslParameters(SSLParameters parameters) { delegate.sslParameters(parameters); return this; }
        @Override public HttpClient.Builder executor(Executor executor) { delegate.executor(executor); return this; }
        @Override public HttpClient.Builder followRedirects(HttpClient.Redirect policy) { delegate.followRedirects(policy); return this; }
        @Override public HttpClient.Builder version(HttpClient.Version version) { delegate.version(version); return this; }
        @Override public HttpClient.Builder priority(int priority) { delegate.priority(priority); return this; }
        @Override public HttpClient.Builder proxy(ProxySelector proxy) { delegate.proxy(proxy); return this; }
        @Override public HttpClient.Builder authenticator(Authenticator authenticator) { delegate.authenticator(authenticator); return this; }
        @Override public HttpClient build() { return http = delegate.build(); }
    }
}
