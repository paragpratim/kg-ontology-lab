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
    void registersAndExecutesMcpTool() {
        when(store.listTypes(5)).thenReturn(List.of(new FusekiStore.TypeResult("urn:repo", "example.Foo", "Class")));
        var callbacks = tools.getToolCallbacks();
        var callback = java.util.Arrays.stream(callbacks)
                .filter(item -> item.getToolDefinition().name().equals("listJavaTypes"))
                .findFirst().orElseThrow();
        assertThat(callback.call("{\"limit\":5}")).contains("example.Foo", "urn:repo");
    }
}
