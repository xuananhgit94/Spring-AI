package com.example.learninghub.springai.controller;

import com.example.learninghub.springai.config.ChatClientConfig;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller 4: Advisors & Conversational Session Memory
 * Demonstrates:
 * 1. Multi-turn chat using the session advisors, with the session id passed via SessionAdvisors.session(id)
 * 2. Reading the stored conversation directly from SessionService
 * 3. Request/Response logging using SimpleLoggerAdvisor with custom log extractors
 * 4. Content moderation and safety guardrails using SafeGuardAdvisor
 * 5. Advisor chaining and execution order rules
 */
@RestController
@RequestMapping("/advisor")
public class AdvisorAndMemoryController {

    private final ChatClient defaultChatClient;
    private final SessionService sessionService;

    public AdvisorAndMemoryController(ChatClient defaultChatClient, SessionService sessionService) {
        this.defaultChatClient = defaultChatClient;
        this.sessionService = sessionService;
    }

    /**
     * 1. Conversational Chat with Session Memory
     * Note: the session id must be supplied on every call via .advisors(SessionAdvisors.session(id));
     * a session that does not exist yet is created on first use.
     * Endpoint: GET /api/spring-ai/advisor/memory-chat?conversationId=conv-001&message=My name is Alice
     * Next call: GET /api/spring-ai/advisor/memory-chat?conversationId=conv-001&message=What is my name?
     */
    @GetMapping("/memory-chat")
    public Map<String, Object> memoryChat(
            @RequestParam(defaultValue = "conv-001") String conversationId,
            @RequestParam(defaultValue = "Hello, my name is Alex. Remember this!") String message) {

        String response = this.defaultChatClient.prompt()
                .advisors(a -> a.advisors(ChatClientConfig.sessionAdvisors(this.sessionService)))
                .advisors(SessionAdvisors.session(conversationId))
                .user(message)
                .call()
                .content();

        return Map.of(
                "conversationId", conversationId,
                "latestResponse", response,
                "historyMessageCount", history(conversationId).size()
        );
    }

    /**
     * 2. Inspect or clear the stored conversation
     * Endpoint: GET /api/spring-ai/advisor/memory-history?conversationId=conv-001
     */
    @GetMapping("/memory-history")
    public Map<String, Object> getMemoryHistory(
            @RequestParam(defaultValue = "conv-001") String conversationId,
            @RequestParam(defaultValue = "false") boolean clear) {

        if (clear) {
            if (this.sessionService.findById(conversationId) != null) {
                this.sessionService.delete(conversationId);
            }
            return Map.of("conversationId", conversationId, "status", "CLEARED");
        }

        List<String> messagesFormatted = history(conversationId).stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList();

        return Map.of(
                "conversationId", conversationId,
                "messages", messagesFormatted,
                "promptWindow", ChatClientConfig.MEMORY_WINDOW
        );
    }

    // Unknown sessions have no history yet (they are created on first chat)
    private List<Message> history(String sessionId) {
        if (this.sessionService.findById(sessionId) == null) {
            return List.of();
        }
        return this.sessionService.getActiveMessages(sessionId);
    }

    /**
     * 3. Logging Advisor with custom request/response string formatters
     * Endpoint: GET /api/spring-ai/advisor/custom-logger?message=What is reactive programming?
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
     * Endpoint: GET /api/spring-ai/advisor/safeguard?message=How to leak confidential credentials?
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
