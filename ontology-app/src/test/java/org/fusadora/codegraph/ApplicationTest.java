package org.fusadora.codegraph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.stream.IntStream;

import org.fusadora.codegraph.graph.FusekiStore;
import org.fusadora.codegraph.scan.ScanService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ApplicationTest {
    @Autowired MockMvc mvc;
    @Autowired ToolCallbackProvider tools;
    @MockitoBean ScanService scans;
    @MockitoBean FusekiStore store;

    @Test
    void exposesScannerApi() throws Exception {
        when(scans.scan(anyString())).thenReturn(new ScanService.ScanResult(
                "https://example.org/project.git", "abc", "urn:repo", 2, 3, 4, 5, 1));
        mvc.perform(post("/api/scans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"repositoryUrl\":\"https://example.org/project.git\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.graph").value("urn:repo"))
                .andExpect(jsonPath("$.revision").value("abc")).andExpect(jsonPath("$.types").value(3));
        verify(scans).scan("https://example.org/project.git");
    }

    @Test
    void exposesOpenApiAndSwaggerUi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/scans'].post.requestBody.content['application/json'].schema").exists())
                .andExpect(jsonPath("$.paths['/api/scans'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/chat'].post.requestBody.content['application/json'].schema").exists());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    void servesRepositoryChatUi() throws Exception {
        mvc.perform(get("/chat/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Repository chat")));
        mvc.perform(get("/chat/chat.js")).andExpect(status().isOk());
        mvc.perform(get("/chat/chat.css")).andExpect(status().isOk());
    }

    @Test
    void exposesReadOnlyGraphPagesAndValidatesInput() throws Exception {
        String graph = "https://fusadora.org/kg-ontology-lab/instance/repository/" + "a".repeat(64);
        when(store.listRepositories(201)).thenReturn(List.of(new FusekiStore.RepositoryResult(graph, "demo")));
        when(store.repositoryExists(graph)).thenReturn(true);
        var term = new FusekiStore.GraphTerm("uri", graph, null, null);
        when(store.repositoryTriples(graph, 81, 0)).thenReturn(List.of(
                new FusekiStore.GraphTriple(term, "urn:predicate", new FusekiStore.GraphTerm("literal", "hello", "en", null))));
        mvc.perform(get("/api/graph/repositories")).andExpect(status().isOk())
                .andExpect(jsonPath("$.repositories[0].name").value("demo"));
        mvc.perform(get("/api/graph").param("graph", graph)).andExpect(status().isOk())
                .andExpect(jsonPath("$.triples[0].object.language").value("en"))
                .andExpect(jsonPath("$.hasMore").value(false));
        mvc.perform(get("/api/graph").param("graph", "invalid")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/graph").param("graph", graph).param("offset", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/graph").param("graph", "https://fusadora.org/kg-ontology-lab/instance/repository/" + "b".repeat(64)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/graph/index.html")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("RDF graph explorer")));
    }

    @Test
    void graphPageSignalsMoreResultsAndLimitsTheResponse() throws Exception {
        String graph = "https://fusadora.org/kg-ontology-lab/instance/repository/" + "a".repeat(64);
        var term = new FusekiStore.GraphTerm("uri", graph, null, null);
        var triples = IntStream.range(0, 81)
                .mapToObj(i -> new FusekiStore.GraphTriple(term, "urn:p:" + i, term)).toList();
        when(store.repositoryExists(graph)).thenReturn(true);
        when(store.repositoryTriples(graph, 81, 80)).thenReturn(triples);
        mvc.perform(get("/api/graph").param("graph", graph).param("offset", "80"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.offset").value(80))
                .andExpect(jsonPath("$.triples.length()").value(80))
                .andExpect(jsonPath("$.hasMore").value(true));
        verify(store).graphLabels(graph, triples.subList(0, 80));
    }

    @Test
    void registersAndExecutesMcpTool() {
        when(store.listTypes(5)).thenReturn(List.of(new FusekiStore.TypeResult("urn:repo", "example.Foo", "Class")));
        var callbacks = tools.getToolCallbacks();
        var callback = java.util.Arrays.stream(callbacks)
                .filter(item -> item.getToolDefinition().name().equals("listJavaTypes"))
                .findFirst().orElseThrow();
        assertThat(callback.call("{\"limit\":5}")).contains("example.Foo", "urn:repo");
    }
}
