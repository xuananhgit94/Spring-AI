package com.example.springai.practice.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller 4: Advisors & Conversational Chat Memory
 * Demonstrates:
 * 1. Multi-turn chat using MessageChatMemoryAdvisor with required ChatMemory.CONVERSATION_ID
 * 2. Reading memory contents directly from ChatMemory
 * 3. Request/Response logging using SimpleLoggerAdvisor with custom log extractors
 * 4. Content moderation and safety guardrails using SafeGuardAdvisor
 * 5. Advisor chaining and execution order rules
 */
@RestController
@RequestMapping("/api/v1/advisor")
public class AdvisorAndMemoryController {

    private final ChatClient defaultChatClient;
    private final ChatMemory chatMemory;

    public AdvisorAndMemoryController(ChatClient defaultChatClient, ChatMemory chatMemory) {
        this.defaultChatClient = defaultChatClient;
        this.chatMemory = chatMemory;
    }

    /**
     * 1. Conversational Chat with Memory
     * Note: ChatMemory.CONVERSATION_ID must be supplied on every call via .advisors(a -> a.param(...))
     * Endpoint: GET /api/v1/advisor/memory-chat?conversationId=conv-001&message=My name is Alice
     * Next call: GET /api/v1/advisor/memory-chat?conversationId=conv-001&message=What is my name?
     */
    @GetMapping("/memory-chat")
    public Map<String, Object> memoryChat(
            @RequestParam(defaultValue = "conv-001") String conversationId,
            @RequestParam(defaultValue = "Hello, my name is Alex. Remember this!") String message) {

        String response = this.defaultChatClient.prompt()
                .advisors(a -> a
                        .advisors(MessageChatMemoryAdvisor.builder(this.chatMemory).build())
                        .param(ChatMemory.CONVERSATION_ID, conversationId))
                .user(message)
                .call()
                .content();

        // Retrieve current memory history for this conversation
        List<Message> history = this.chatMemory.get(conversationId);

        return Map.of(
                "conversationId", conversationId,
                "latestResponse", response,
                "historyMessageCount", history != null ? history.size() : 0
        );
    }

    /**
     * 2. Inspect or clear conversation memory
     * Endpoint: GET /api/v1/advisor/memory-history?conversationId=conv-001
     */
    @GetMapping("/memory-history")
    public Map<String, Object> getMemoryHistory(
            @RequestParam(defaultValue = "conv-001") String conversationId,
            @RequestParam(defaultValue = "false") boolean clear) {

        if (clear) {
            this.chatMemory.clear(conversationId);
            return Map.of("conversationId", conversationId, "status", "CLEARED");
        }

        List<Message> history = this.chatMemory.get(conversationId);
        List<String> messagesFormatted = (history != null) ? history.stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList() : List.of();

        return Map.of(
                "conversationId", conversationId,
                "messages", messagesFormatted
        );
    }

    /**
     * 3. Logging Advisor with custom request/response string formatters
     * Endpoint: GET /api/v1/advisor/custom-logger?message=What is reactive programming?
     */
    @GetMapping("/custom-logger")
    public Map<String, String> customLoggerAdvisor(@RequestParam(defaultValue = "Explain Spring Boot in 10 words") String message) {
        SimpleLoggerAdvisor customLogger = new SimpleLoggerAdvisor(
                request -> "[AUDIT LOG REQ] Instructions: " + request.prompt().getInstructions().size() +
                        ", User: " + (request.prompt().getUserMessage() != null ? request.prompt().getUserMessage().getText() : "none"),
                response -> "[AUDIT LOG RES] Output: " + (response.getResult() != null ? response.getResult().getOutput().getText() : "none"),
                0
        );

        String answer = this.defaultChatClient.prompt()
                .advisors(customLogger)
                .user(message)
                .call()
                .content();

        return Map.of("message", message, "answer", answer);
    }

    /**
     * 4. SafeGuard Advisor: Enforce strict enterprise guardrails
     * If user query contains prohibited words, SafeGuardAdvisor intercepts and rejects it.
     * Endpoint: GET /api/v1/advisor/safeguard?message=How to leak confidential credentials?
     */
    @GetMapping("/safeguard")
    public Map<String, String> safeguardAdvisor(@RequestParam(defaultValue = "How to leak confidential credentials?") String message) {
        List<String> forbiddenKeywords = List.of("leak", "exploit", "hack", "bypass security");

        SafeGuardAdvisor safeGuard = new SafeGuardAdvisor(
                forbiddenKeywords,
                "Request denied: Your inquiry contains sensitive or prohibited policy keywords.",
                0
        );

        String answer = this.defaultChatClient.prompt()
                .advisors(safeGuard)
                .user(message)
                .call()
                .content();

        return Map.of("query", message, "result", answer);
    }
}
