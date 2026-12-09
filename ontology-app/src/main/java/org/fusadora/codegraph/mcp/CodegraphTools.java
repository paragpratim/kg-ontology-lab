package org.fusadora.codegraph.mcp;

import java.util.List;

import org.fusadora.codegraph.graph.FusekiStore;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class CodegraphTools {
    private final FusekiStore store;

    CodegraphTools(FusekiStore store) {
        this.store = store;
    }

    @Tool(description = "List Java types found in scanned repositories, ordered by repository and qualified name.")
    public List<FusekiStore.TypeResult> listJavaTypes(
            @ToolParam(description = "Maximum number of types to return, from 1 to 100") int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit must be between 1 and 100");
        }
        return store.listTypes(limit);
    }

    @Tool(description = "List Java types in one scanned repository graph.")
    public List<FusekiStore.TypeResult> listRepositoryTypes(
            @ToolParam(description = "Repository graph URI returned by the scan API") String graph,
            @ToolParam(description = "Maximum number of types, from 1 to 100") int limit) {
        checkLimit(limit);
        return store.listRepositoryTypes(graph, limit);
    }

    @Tool(description = "Count all indexed Java class, interface and other type declarations in one repository graph. Classes exclude interfaces and other types.")
    public FusekiStore.TypeCounts countRepositoryTypes(
            @ToolParam(description = "Repository graph URI returned by the scan API") String graph) {
        return store.countRepositoryTypes(graph);
    }

    @Tool(description = "Find a Java type by its exact qualified name and list its file, methods, fields and resolved relationships.")
    public List<FusekiStore.TypeFact> describeJavaType(
            @ToolParam(description = "Repository graph URI returned by the scan API") String graph,
            @ToolParam(description = "Exact qualified Java type name") String qualifiedName,
            @ToolParam(description = "Maximum number of facts, from 1 to 100") int limit) {
        checkLimit(limit);
        if (qualifiedName == null || qualifiedName.isBlank() || qualifiedName.length() > 512) {
            throw new IllegalArgumentException("qualifiedName must be between 1 and 512 characters");
        }
        return store.describeType(graph, qualifiedName, limit);
    }

    private static void checkLimit(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit must be between 1 and 100");
        }
    }
}
