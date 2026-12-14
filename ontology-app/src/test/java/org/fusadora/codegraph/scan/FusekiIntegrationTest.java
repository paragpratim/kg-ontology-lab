package org.fusadora.codegraph.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.jena.fuseki.main.FusekiServer;
import org.apache.jena.query.DatasetFactory;
import org.fusadora.codegraph.graph.FusekiStore;
import org.fusadora.codegraph.graph.Vocabulary;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.vocabulary.RDF;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FusekiIntegrationTest {
    @TempDir Path root;

    @Test
    void listsRepositoriesAndReadsBoundedRdfPagesFromOnlyTheSelectedGraph() {
        var dataset = DatasetFactory.createTxnMem();
        FusekiServer server = FusekiServer.create().port(0).add("/codegraph", dataset, true).build();
        server.start();
        try {
            var store = new FusekiStore("http://127.0.0.1:" + server.getPort() + "/codegraph");
            var model = ModelFactory.createDefaultModel();
            var repository = model.createResource("urn:repo:one");
            repository.addProperty(RDF.type, Vocabulary.type(model, "Repository"))
                    .addProperty(Vocabulary.property(model, "name"), "demo")
                    .addProperty(model.createProperty("urn:language"), model.createLiteral("Hello", "en"));
            for (int i = 0; i < 85; i++) {
                repository.addProperty(model.createProperty("urn:property:" + i), "value" + i);
                var resource = model.createResource("urn:node:" + "a".repeat(150) + i);
                resource.addProperty(Vocabulary.property(model, "name"), "node" + i);
            }
            store.replaceGraph("urn:repo:one", model);
            var other = ModelFactory.createDefaultModel();
            other.createResource("urn:repo:two").addProperty(RDF.type, Vocabulary.type(other, "Repository"))
                    .addProperty(Vocabulary.property(other, "name"), "other");
            store.replaceGraph("urn:repo:two", other);
            assertThat(store.listRepositories(10)).extracting(FusekiStore.RepositoryResult::name)
                    .containsExactly("demo", "other");
            var first = store.repositoryTriples("urn:repo:one", 81, 0);
            var rest = store.repositoryTriples("urn:repo:one", 81, 81);
            assertThat(first).hasSize(81);
            assertThat(rest).hasSize(81);
            assertThat(first).noneMatch(triple -> triple.subject().value().equals("urn:repo:two"));
            var nodes = store.repositoryTriples("urn:repo:one", 200, 0);
            assertThat(nodes).anyMatch(triple -> triple.object().type().equals("literal")
                    && "en".equals(triple.object().language()) && "Hello".equals(triple.object().value()));
            assertThat(store.graphLabels("urn:repo:one", nodes)).hasSize(86).containsEntry("urn:repo:one", "demo");
        } finally {
            server.stop();
            dataset.close();
        }
    }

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
