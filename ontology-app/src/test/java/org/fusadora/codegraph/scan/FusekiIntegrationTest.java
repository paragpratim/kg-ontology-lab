package org.fusadora.codegraph.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.jena.fuseki.main.FusekiServer;
import org.apache.jena.query.DatasetFactory;
import org.fusadora.codegraph.graph.FusekiStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FusekiIntegrationTest {
    @TempDir Path root;

    @Test
    void rescanningReplacesOneGraphWithoutChangingAnother() throws Exception {
        var dataset = DatasetFactory.createTxnMem();
        FusekiServer server = FusekiServer.create().port(0).add("/codegraph", dataset, true).build();
        server.start();
        try {
            FusekiStore store = new FusekiStore("http://127.0.0.1:" + server.getPort() + "/codegraph");
            JavaSourceScanner scanner = new JavaSourceScanner();
            Path file = root.resolve("Example.java");
            Files.writeString(file, "class First {}");
            store.replaceGraph("urn:repo:one", scanner.scan(root, "urn:repo:one", "one").model());
            store.replaceGraph("urn:repo:two", scanner.scan(root, "urn:repo:two", "two").model());
            Files.writeString(file, "class Second {}");
            store.replaceGraph("urn:repo:one", scanner.scan(root, "urn:repo:one", "one").model());
            assertThat(store.listTypes(10)).containsExactly(
                    new FusekiStore.TypeResult("urn:repo:one", "Second", "Class"),
                    new FusekiStore.TypeResult("urn:repo:two", "First", "Class"));
        } finally {
            server.stop();
            dataset.close();
        }
    }
}
