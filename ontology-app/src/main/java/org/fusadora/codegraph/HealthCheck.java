package org.fusadora.codegraph;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;

public final class HealthCheck {
    private HealthCheck() {
    }

    public static void main(String[] args) throws IOException {
        var connection = (HttpURLConnection) URI.create("http://127.0.0.1:8080/v3/api-docs")
                .toURL().openConnection();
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
