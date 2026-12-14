package org.fusadora.codegraph.graph;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.ParameterizedSparqlString;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.apache.jena.sparql.exec.http.QueryExecutionHTTPBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FusekiStore {
    private final String datasetUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public FusekiStore(@Value("${codegraph.fuseki.dataset-url}") String datasetUrl) {
        this.datasetUrl = datasetUrl.replaceAll("/+$", "");
    }

    public void replaceGraph(String graph, Model model) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        RDFDataMgr.write(output, model, Lang.TURTLE);
        URI endpoint = URI.create(datasetUrl + "/data?graph=" + URLEncoder.encode(graph, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofMinutes(2))
                .header("Content-Type", "text/turtle")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(output.toByteArray())).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Fuseki graph update failed with HTTP " + response.statusCode() + ": " + response.body());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Could not write to Fuseki", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Fuseki update was interrupted", ex);
        }
    }

    public List<TypeResult> listTypes(int limit) {
        String query = """
                PREFIX java: <%s>
                SELECT ?graph ?name ?kind WHERE {
                  GRAPH ?graph {
                    ?file java:declaresType ?type .
                    ?type a ?kind ; java:qualifiedName ?name .
                    VALUES ?kind { java:Class java:Interface java:Type }
                  }
                }
                ORDER BY ?graph ?name
                LIMIT %d
                """.formatted(Vocabulary.NS, limit);
        List<TypeResult> results = new ArrayList<>();
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query)) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                results.add(new TypeResult(row.getResource("graph").getURI(),
                        row.getLiteral("name").getString(), row.getResource("kind").getLocalName()));
            }
        }
        return results;
    }

    public boolean repositoryExists(String graph) {
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                PREFIX java: <%s>
                ASK { GRAPH ?graph { ?graph a java:Repository } }
                """.formatted(Vocabulary.NS));
        query.setIri("graph", graph);
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query.toString())) {
            return execution.execAsk();
        }
    }

    public List<RepositoryResult> listRepositories(int limit) {
        String query = """
                PREFIX java: <%s>
                SELECT ?graph ?name WHERE {
                  GRAPH ?graph {
                    ?graph a java:Repository ; java:name ?name .
                  }
                }
                ORDER BY ?name ?graph LIMIT %d
                """.formatted(Vocabulary.NS, limit);
        List<RepositoryResult> results = new ArrayList<>();
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query)) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                results.add(new RepositoryResult(row.getResource("graph").getURI(), row.getLiteral("name").getString()));
            }
        }
        return results;
    }

    public List<GraphTriple> repositoryTriples(String graph, int limit, int offset) {
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                SELECT ?subject ?predicate ?object WHERE {
                  GRAPH ?graph { ?subject ?predicate ?object }
                }
                ORDER BY ?subject ?predicate ?object LIMIT %d OFFSET %d
                """.formatted(limit, offset));
        query.setIri("graph", graph);
        List<GraphTriple> triples = new ArrayList<>();
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query.toString())) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                triples.add(new GraphTriple(graphTerm(row.get("subject")), row.getResource("predicate").getURI(),
                        graphTerm(row.get("object"))));
            }
        }
        return triples;
    }

    public Map<String, String> graphLabels(String graph, List<GraphTriple> triples) {
        Set<String> resources = new LinkedHashSet<>();
        for (GraphTriple triple : triples) {
            if (triple.subject().type().equals("uri")) resources.add(triple.subject().value());
            if (triple.object().type().equals("uri")) resources.add(triple.object().value());
        }
        if (resources.isEmpty()) return Map.of();
        StringBuilder values = new StringBuilder();
        for (int i = 0; i < resources.size(); i++) values.append("?node").append(i).append(' ');
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                PREFIX java: <%s>
                SELECT ?node (MIN(STR(?label)) AS ?name) WHERE {
                  GRAPH ?graph {
                    VALUES ?node { %s }
                    VALUES ?property { java:qualifiedName java:name java:path java:signature }
                    ?node ?property ?label .
                    FILTER(isLiteral(?label))
                  }
                }
                GROUP BY ?node
                """.formatted(Vocabulary.NS, values));
        query.setIri("graph", graph);
        int index = 0;
        for (String resource : resources) query.setIri("node" + index++, resource);
        Map<String, String> labels = new LinkedHashMap<>();
        try (QueryExecution execution = QueryExecutionHTTPBuilder.service(datasetUrl + "/query")
                .queryString(query.toString()).postQuery().build()) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                labels.put(row.getResource("node").getURI(), row.getLiteral("name").getString());
            }
        }
        return labels;
    }

    private GraphTerm graphTerm(RDFNode node) {
        if (node.isLiteral()) {
            var literal = node.asLiteral();
            return new GraphTerm("literal", literal.getLexicalForm(), literal.getLanguage(), literal.getDatatypeURI());
        }
        var resource = node.asResource();
        return resource.isAnon()
                ? new GraphTerm("blank", resource.getId().getLabelString(), null, null)
                : new GraphTerm("uri", resource.getURI(), null, null);
    }

    public TypeCounts countRepositoryTypes(String graph) {
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                PREFIX java: <%s>
                SELECT ?kind (COUNT(DISTINCT ?type) AS ?count) WHERE {
                  GRAPH ?graph {
                    ?file java:declaresType ?type .
                    ?type a ?kind .
                    VALUES ?kind { java:Class java:Interface java:Type }
                  }
                }
                GROUP BY ?kind
                """.formatted(Vocabulary.NS));
        query.setIri("graph", graph);
        long classes = 0;
        long interfaces = 0;
        long otherTypes = 0;
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query.toString())) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                long count = row.getLiteral("count").getLong();
                switch (row.getResource("kind").getURI()) {
                    case Vocabulary.NS + "Class" -> classes = count;
                    case Vocabulary.NS + "Interface" -> interfaces = count;
                    case Vocabulary.NS + "Type" -> otherTypes = count;
                    default -> throw new IllegalStateException("Unexpected type kind in repository count");
                }
            }
        }
        return new TypeCounts(classes, interfaces, otherTypes, classes + interfaces + otherTypes);
    }

    public List<TypeResult> listRepositoryTypes(String graph, int limit) {
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                PREFIX java: <%s>
                SELECT ?name ?kind WHERE {
                  GRAPH ?graph {
                    ?file java:declaresType ?type .
                    ?type a ?kind ; java:qualifiedName ?name .
                    VALUES ?kind { java:Class java:Interface java:Type }
                  }
                }
                ORDER BY ?name LIMIT %d
                """.formatted(Vocabulary.NS, limit));
        query.setIri("graph", graph);
        List<TypeResult> results = new ArrayList<>();
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query.toString())) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                results.add(new TypeResult(graph, row.getLiteral("name").getString(),
                        row.getResource("kind").getLocalName()));
            }
        }
        return results;
    }

    public List<TypeFact> describeType(String graph, String qualifiedName, int limit) {
        ParameterizedSparqlString query = new ParameterizedSparqlString("""
                PREFIX java: <%s>
                SELECT ?path ?type ?kind ?value WHERE {
                  GRAPH ?graph {
                    ?file java:path ?path ; java:declaresType ?type .
                    ?type java:qualifiedName ?requestedName .
                    { ?type a ?class . VALUES ?class { java:Class java:Interface java:Type }
                      BIND("type" AS ?kind) BIND(STR(?class) AS ?value) }
                    UNION { ?type java:hasMethod ?method . ?method java:signature ?value . BIND("method" AS ?kind) }
                    UNION { ?type java:hasField ?field . ?field java:name ?value . BIND("field" AS ?kind) }
                    UNION { ?type java:extendsType ?parent . ?parent java:qualifiedName ?value . BIND("extends" AS ?kind) }
                    UNION { ?type java:implementsInterface ?parent . ?parent java:qualifiedName ?value . BIND("implements" AS ?kind) }
                    UNION { ?type java:hasMethod ?method . ?method java:signature ?signature ; java:calls ?target .
                            ?owner java:hasMethod ?target ; java:qualifiedName ?ownerName .
                            ?target java:signature ?targetSignature .
                            BIND("calls" AS ?kind)
                            BIND(CONCAT(?signature, " -> ", ?ownerName, ".", ?targetSignature) AS ?value) }
                  }
                }
                ORDER BY ?path ?kind ?value LIMIT %d
                """.formatted(Vocabulary.NS, limit));
        query.setIri("graph", graph);
        query.setLiteral("requestedName", qualifiedName);
        List<TypeFact> results = new ArrayList<>();
        try (QueryExecution execution = QueryExecution.service(datasetUrl + "/query", query.toString())) {
            ResultSet rows = execution.execSelect();
            while (rows.hasNext()) {
                QuerySolution row = rows.next();
                results.add(new TypeFact(row.getResource("type").getURI(), row.getLiteral("path").getString(),
                        row.getLiteral("kind").getString(), row.getLiteral("value").getString()));
            }
        }
        return results;
    }

    public record TypeResult(String repositoryGraph, String qualifiedName, String kind) {
    }

    public record RepositoryResult(String graph, String name) {
    }

    public record GraphTerm(String type, String value, String language, String datatype) {
    }

    public record GraphTriple(GraphTerm subject, String predicate, GraphTerm object) {
    }

    public record TypeCounts(long classes, long interfaces, long otherTypes, long totalTypes) {
    }

    public record TypeFact(String typeUri, String path, String kind, String value) {
    }
}
