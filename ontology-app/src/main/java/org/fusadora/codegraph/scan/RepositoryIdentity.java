package org.fusadora.codegraph.scan;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

import org.fusadora.codegraph.graph.Vocabulary;

final class RepositoryIdentity {
    private RepositoryIdentity() {
    }

    static URI validate(String value) {
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getFragment() != null || uri.getQuery() != null
                    || uri.getPath() == null || uri.getPath().isBlank() || uri.getPath().endsWith("/")) {
                throw new IllegalArgumentException("Repository must be a public HTTPS Git URL without credentials, query, or fragment");
            }
            return new URI("https", null, uri.getHost().toLowerCase(Locale.ROOT), uri.getPort(), uri.getPath(), null, null);
        } catch (URISyntaxException | NullPointerException ex) {
            throw new IllegalArgumentException("Invalid repository URL", ex);
        }
    }

    static String graph(URI uri) {
        return Vocabulary.INSTANCE + "repository/" + hash(uri.toASCIIString());
    }

    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
