package org.fusadora.codegraph.api;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.fusadora.codegraph.graph.FusekiStore;
import org.fusadora.codegraph.graph.Vocabulary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/graph")
class GraphController {
    private static final Pattern GRAPH = Pattern.compile(Pattern.quote(Vocabulary.INSTANCE + "repository/") + "[0-9a-f]{64}");
    private static final int PAGE_SIZE = 80;
    private static final int REPOSITORY_LIMIT = 200;
    private final FusekiStore store;

    GraphController(FusekiStore store) {
        this.store = store;
    }

    @GetMapping("/repositories")
    Repositories repositories() {
        var rows = store.listRepositories(REPOSITORY_LIMIT + 1);
        return new Repositories(rows.subList(0, Math.min(rows.size(), REPOSITORY_LIMIT)), rows.size() > REPOSITORY_LIMIT);
    }

    @GetMapping
    GraphPage graph(@RequestParam String graph, @RequestParam(defaultValue = "0") int offset) {
        if (!GRAPH.matcher(graph).matches() || offset < 0 || offset > 1_000_000) {
            throw new IllegalArgumentException("Invalid repository graph or page offset");
        }
        if (!store.repositoryExists(graph)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Repository graph not found; scan it first");
        }
        var rows = store.repositoryTriples(graph, PAGE_SIZE + 1, offset);
        var page = rows.subList(0, Math.min(rows.size(), PAGE_SIZE));
        return new GraphPage(page, store.graphLabels(graph, page), offset, PAGE_SIZE, rows.size() > PAGE_SIZE);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }

    record Repositories(List<FusekiStore.RepositoryResult> repositories, boolean truncated) {
    }

    record GraphPage(List<FusekiStore.GraphTriple> triples, Map<String, String> labels,
            int offset, int pageSize, boolean hasMore) {
    }
}
