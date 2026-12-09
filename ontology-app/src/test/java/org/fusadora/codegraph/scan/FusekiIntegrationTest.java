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
    void describesDeclaredMembersAndResolvedRelationships() throws Exception {
        var dataset = DatasetFactory.createTxnMem();
        FusekiServer server = FusekiServer.create().port(0).add("/codegraph", dataset, true).build();
        server.start();
        try {
            FusekiStore store = new FusekiStore("http://127.0.0.1:" + server.getPort() + "/codegraph");
            Files.writeString(root.resolve("Worker.java"), """
                    package example;
                    interface Service { void run(); }
                    class Base { void helper() {} }
                    class Worker extends Base implements Service {
                        int count;
                        public void run() { helper(); }
                    }
                    """);
            store.replaceGraph("urn:repo:one", new JavaSourceScanner().scan(root, "urn:repo:one", "one").model());
            assertThat(store.describeType("urn:repo:one", "example.Worker", 100))
                    .extracting(fact -> fact.kind() + ":" + fact.value())
                    .contains("method:run()", "field:count", "extends:example.Base", "implements:example.Service",
                            "calls:run() -> example.Base.helper()");
            assertThat(store.describeType("urn:repo:one", "example.Worker", 2)).hasSize(2);
        } finally {
            server.stop();
            dataset.close();
        }
    }

    @Test
    void countsAllDeclarationsByKindOnlyWithinTheSelectedGraph() throws Exception {
        var dataset = DatasetFactory.createTxnMem();
        FusekiServer server = FusekiServer.create().port(0).add("/codegraph", dataset, true).build();
        server.start();
        try {
            FusekiStore store = new FusekiStore("http://127.0.0.1:" + server.getPort() + "/codegraph");
            JavaSourceScanner scanner = new JavaSourceScanner();
            Path file = root.resolve("Types.java");
            StringBuilder source = new StringBuilder("interface Service {} record Data(int n) {} ");
            for (int i = 0; i < 25; i++) {
                source.append("class Type").append(i).append(" {} ");
            }
            Files.writeString(file, source);
            store.replaceGraph("urn:repo:one", scanner.scan(root, "urn:repo:one", "one").model());
            Files.writeString(file, "class Other {}");
            store.replaceGraph("urn:repo:two", scanner.scan(root, "urn:repo:two", "two").model());
            assertThat(store.countRepositoryTypes("urn:repo:one"))
                    .isEqualTo(new FusekiStore.TypeCounts(25, 1, 1, 27));
            assertThat(store.countRepositoryTypes("urn:repo:two"))
                    .isEqualTo(new FusekiStore.TypeCounts(1, 0, 0, 1));
            assertThat(store.countRepositoryTypes("urn:repo:empty"))
                    .isEqualTo(new FusekiStore.TypeCounts(0, 0, 0, 0));
            assertThat(store.listRepositoryTypes("urn:repo:one", 20)).hasSize(20);
        } finally {
            server.stop();
            dataset.close();
        }
    }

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
            assertThat(store.repositoryExists("urn:repo:one")).isTrue();
            assertThat(store.repositoryExists("urn:repo:missing")).isFalse();
            assertThat(store.listRepositoryTypes("urn:repo:one", 10))
                    .containsExactly(new FusekiStore.TypeResult("urn:repo:one", "Second", "Class"));
            assertThat(store.describeType("urn:repo:one", "Second", 10))
                    .extracting(FusekiStore.TypeFact::kind).containsExactly("type");
            assertThat(store.describeType("urn:repo:one", "First", 10)).isEmpty();
            assertThat(store.describeType("urn:repo:one", "Second\" ) } UNION { ?s ?p ?o", 10)).isEmpty();
        } finally {
            server.stop();
            dataset.close();
        }
    }
}
