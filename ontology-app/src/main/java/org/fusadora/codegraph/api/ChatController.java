package org.fusadora.codegraph.api;

import java.util.Map;

import org.fusadora.codegraph.chat.RepositoryChatService;
import org.fusadora.codegraph.chat.RepositoryChatService.ChatBackendException;
import org.fusadora.codegraph.chat.RepositoryChatService.ChatRequest;
import org.fusadora.codegraph.chat.RepositoryChatService.ChatResponse;
import org.fusadora.codegraph.chat.RepositoryChatService.RepositoryNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
class ChatController {
    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private final RepositoryChatService chat;

    ChatController(RepositoryChatService chat) {
        this.chat = chat;
    }

    @PostMapping
    ChatResponse chat(@RequestBody ChatRequest request) {
        return chat.chat(request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(RepositoryNotFoundException.class)
    ResponseEntity<Map<String, String>> missingRepository() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Repository graph not found; scan it first"));
    }

    @ExceptionHandler(ChatBackendException.class)
    ResponseEntity<Map<String, String>> backendFailure(ChatBackendException ex) {
        log.error("Repository chat backend failed", ex);
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", ex.getMessage()));
    }
}
