package org.fusadora.codegraph;

import org.fusadora.codegraph.mcp.CodegraphTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class CodegraphApplication {
    public static void main(String[] args) {
        SpringApplication.run(CodegraphApplication.class, args);
    }

    @Bean
    ToolCallbackProvider codegraphToolCallbacks(CodegraphTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }
}
