package org.fusadora.codegraph;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Map;

public final class HealthCheck {
    private HealthCheck() {
    }

    public static void main(String[] args) throws IOException {
        check(probeUri(System.getenv()));
    }

    static URI probeUri(Map<String, String> environment) {
        String url = environment.get("HEALTHCHECK_URL");
        if (url != null && !url.isBlank()) {
            return URI.create(url);
        }
        String port = environment.getOrDefault("SERVER_PORT", "8080");
        return URI.create("http://127.0.0.1:" + port + "/v3/api-docs");
    }

    static void check(URI uri) throws IOException {
        var connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(3000);
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("Application health check returned HTTP " + status);
            }
        } finally {
            connection.disconnect();
        }
    }
}
