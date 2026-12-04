package org.fusadora.codegraph.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FusekiStoreTest {
    private HttpServer server;
    private FusekiStore store;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        store = new FusekiStore("http://127.0.0.1:" + server.getAddress().getPort() + "/codegraph");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void replacesOnlyTheNamedGraphAndSurfacesFailure() {
        AtomicReference<String> request = new AtomicReference<>();
        server.createContext("/codegraph/data", exchange -> {
            request.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawQuery() + " "
                    + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        var model = ModelFactory.createDefaultModel();
        model.createResource("urn:subject").addProperty(model.createProperty("urn:predicate"), "value");
        store.replaceGraph("urn:repo:1", model);
        assertThat(request.get()).startsWith("PUT graph=urn%3Arepo%3A1 ").contains("urn:subject", "value");
        server.removeContext("/codegraph/data");
        server.createContext("/codegraph/data", exchange -> {
            byte[] body = "unavailable".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        assertThatThrownBy(() -> store.replaceGraph("urn:repo:1", model))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("503");
    }

    @Test
    void queriesTypesFromNamedGraphs() {
        server.createContext("/codegraph/query", exchange -> {
            byte[] body = """
                    {"head":{"vars":["graph","name","kind"]},"results":{"bindings":[
                    {"graph":{"type":"uri","value":"urn:repo:1"},
                     "name":{"type":"literal","value":"example.Worker"},
                     "kind":{"type":"uri","value":"https://fusadora.org/kg-ontology-lab/java#Class"}}
                    ]}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/sparql-results+json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        assertThat(store.listTypes(5)).containsExactly(new FusekiStore.TypeResult("urn:repo:1", "example.Worker", "Class"));
    }
}
