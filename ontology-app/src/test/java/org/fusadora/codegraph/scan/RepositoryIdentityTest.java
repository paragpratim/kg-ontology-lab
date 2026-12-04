package org.fusadora.codegraph.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RepositoryIdentityTest {
    @Test
    void acceptsHttpsAndProducesStableRepositoryGraphs() {
        var uri = RepositoryIdentity.validate("HTTPS://GITHUB.COM/example/project.git");
        assertThat(uri.toString()).isEqualTo("https://github.com/example/project.git");
        assertThat(RepositoryIdentity.graph(uri))
                .startsWith("https://fusadora.org/kg-ontology-lab/instance/repository/")
                .isEqualTo(RepositoryIdentity.graph(RepositoryIdentity.validate("https://github.com/example/project.git")))
                .isNotEqualTo(RepositoryIdentity.graph(RepositoryIdentity.validate("https://github.com/example/other.git")));
    }

    @Test
    void rejectsUnsupportedOrCredentialedUrls() {
        for (String url : new String[] {"file:///tmp/repo", "http://example.org/repo", "https://user:secret@example.org/repo",
                "https://example.org/repo?token=secret", "https://example.org/", ""}) {
            assertThatThrownBy(() -> RepositoryIdentity.validate(url)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> RepositoryIdentity.validate(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
