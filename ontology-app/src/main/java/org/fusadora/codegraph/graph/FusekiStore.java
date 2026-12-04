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
import java.util.List;

import org.apache.jena.query.QueryExecution;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.query.ResultSet;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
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

    public record TypeResult(String repositoryGraph, String qualifiedName, String kind) {
    }
}
