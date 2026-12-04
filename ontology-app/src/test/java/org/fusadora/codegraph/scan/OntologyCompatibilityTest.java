package org.fusadora.codegraph.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.RDF;
import org.fusadora.codegraph.graph.Vocabulary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OntologyCompatibilityTest {
    @TempDir Path root;

    @Test
    void emittedVocabularyTermsAreDeclaredInOntology() throws Exception {
        Path ontologyPath = Path.of(System.getProperty("basedir"), "..", "ontologies", "java-source.ttl");
        Model ontology = RDFDataMgr.loadModel(ontologyPath.toUri().toString());
        assertThat(ontology.contains(ontology.createResource("https://fusadora.org/kg-ontology-lab/java"),
                RDF.type, OWL.Ontology)).isTrue();
        Files.writeString(root.resolve("Example.java"), """
                package example;
                interface Service { void run(); }
                class Base { void helper() {} }
                class Worker extends Base implements Service {
                    int count;
                    public void run() { helper(); }
                }
                record Data(int number) {}
                """);
        Model data = new JavaSourceScanner().scan(root, Vocabulary.INSTANCE + "repository/test", "test").model();
        var statements = data.listStatements();
        while (statements.hasNext()) {
            var statement = statements.nextStatement();
            if (!statement.getPredicate().equals(RDF.type)) {
                assertThat(statement.getPredicate().getURI()).startsWith(Vocabulary.NS);
                assertThat(ontology.contains(statement.getPredicate(), RDF.type, OWL.ObjectProperty)
                        || ontology.contains(statement.getPredicate(), RDF.type, OWL.DatatypeProperty))
                        .as("declared property %s", statement.getPredicate()).isTrue();
            }
            if (statement.getPredicate().equals(RDF.type) && statement.getObject().isURIResource()) {
                var type = statement.getResource();
                assertThat(type.getURI()).startsWith(Vocabulary.NS);
                assertThat(ontology.contains(type, RDF.type, OWL.Class))
                        .as("declared class %s", type).isTrue();
            }
        }
    }
}
