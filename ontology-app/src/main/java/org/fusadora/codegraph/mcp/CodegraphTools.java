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
}
