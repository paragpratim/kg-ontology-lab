package org.fusadora.codegraph.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;
import org.fusadora.codegraph.graph.Vocabulary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaSourceScannerTest {
    @TempDir
    Path root;

    @Test
    void extractsDeclarationsAndResolvedRelationships() throws IOException {
        write("src/main/java/example/Service.java", """
                package example;
                interface Service { void run(); }
                class Base { void helper(String s) {} void helper(int n) {} }
                class Worker extends Base implements Service {
                    int count, total;
                    public void run() { helper("hello"); missing(); }
                    class Nested { void nested() {} }
                }
                record Data(int number) {}
                """);

        JavaSourceScanner.ScanData scan = new JavaSourceScanner().scan(root, "urn:test:repo", "repo");
        Model model = scan.model();
        assertThat(scan.files()).isEqualTo(1);
        assertThat(scan.types()).isEqualTo(5);
        assertThat(scan.methods()).isEqualTo(5);
        assertThat(scan.fields()).isEqualTo(2);
        assertThat(scan.omittedRelationships()).isEqualTo(1);
        Resource service = findType(model, "example.Service");
        Resource base = findType(model, "example.Base");
        Resource worker = findType(model, "example.Worker");
        assertThat(model.contains(worker, Vocabulary.property(model, "extendsType"), base)).isTrue();
        assertThat(model.contains(worker, Vocabulary.property(model, "implementsInterface"), service)).isTrue();
        Resource run = findMethod(model, worker, "run()");
        Resource helper = findMethod(model, base, "helper(String)");
        Resource otherHelper = findMethod(model, base, "helper(int)");
        assertThat(model.contains(run, Vocabulary.property(model, "calls"), helper)).isTrue();
        assertThat(model.contains(run, Vocabulary.property(model, "calls"), otherHelper)).isFalse();
        assertThat(model.listObjectsOfProperty(run, Vocabulary.property(model, "calls")).toList()).hasSize(1);
        assertThat(model.contains(findType(model, "example.Data"), RDF.type, Vocabulary.type(model, "Type"))).isTrue();
        assertThat(findType(model, "example.Worker.Nested")).isNotNull();
    }

    @Test
    void stableIdentifiersAndFailuresDoNotProducePartialResults() throws IOException {
        Path file = write("src/example/Example.java", "package example; class Example { void run() {} }");
        JavaSourceScanner scanner = new JavaSourceScanner();
        Model first = scanner.scan(root, "urn:test:repo", "repo").model();
        Model second = scanner.scan(root, "urn:test:repo", "repo").model();
        assertThat(first.isIsomorphicWith(second)).isTrue();
        Files.writeString(file, "package example; class Example { void broken( }");
        assertThatThrownBy(() -> scanner.scan(root, "urn:test:repo", "repo"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Example.java");
    }

    private Path write(String relative, String contents) throws IOException {
        Path path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, contents);
    }

    private Resource findType(Model model, String name) {
        return model.listResourcesWithProperty(Vocabulary.property(model, "qualifiedName"), name)
                .filterKeep(resource -> model.contains(resource, RDF.type, Vocabulary.type(model, "Class"))
                        || model.contains(resource, RDF.type, Vocabulary.type(model, "Interface"))
                        || model.contains(resource, RDF.type, Vocabulary.type(model, "Type")))
                .next();
    }

    private Resource findMethod(Model model, Resource type, String signature) {
        return model.listObjectsOfProperty(type, Vocabulary.property(model, "hasMethod"))
                .mapWith(node -> node.asResource())
                .filterKeep(resource -> model.contains(resource, Vocabulary.property(model, "signature"), signature))
                .next();
    }
}
