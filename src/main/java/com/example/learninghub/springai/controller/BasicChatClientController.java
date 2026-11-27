package com.example.learninghub.springai.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controller 1: Basic ChatClient Fluent API & Prompt Templating
 * Demonstrates:
 * 1. Simple call().content()
 * 2. prompt(String), prompt(Prompt), prompt()
 * 3. User and System prompt templates with runtime parameters
 * 4. Custom TemplateRenderer with '<' and '>' delimiters
 * 5. Message metadata (User & System message metadata)
 * 6. Default system text with parameters (pirate example)
 * 7. ChatClient.mutate() for derivative client configurations
 */
@RestController
@RequestMapping("/basic")
public class BasicChatClientController {

    private final ChatClient defaultChatClient;
    private final ChatClient pirateChatClient;
    private final ChatClient customDelimiterChatClient;
    private final ChatClient fastGroqChatClient;
    private final ChatClient reasoningGroqChatClient;

    @Value("classpath:spring-ai/prompts/technical-analysis.st")
    private Resource technicalAnalysisResource;

    public BasicChatClientController(
            ChatClient defaultChatClient,
            @Qualifier("pirateChatClient") ChatClient pirateChatClient,
            @Qualifier("customDelimiterChatClient") ChatClient customDelimiterChatClient,
            @Qualifier("fastGroqChatClient") ChatClient fastGroqChatClient,
            @Qualifier("reasoningGroqChatClient") ChatClient reasoningGroqChatClient) {
        this.defaultChatClient = defaultChatClient;
        this.pirateChatClient = pirateChatClient;
        this.customDelimiterChatClient = customDelimiterChatClient;
        this.fastGroqChatClient = fastGroqChatClient;
        this.reasoningGroqChatClient = reasoningGroqChatClient;
    }

    /**
     * 1. Simple User Generation
     * Endpoint: GET /api/spring-ai/basic/simple?message=Hello
     */
    @GetMapping("/simple")
    public Map<String, String> simpleGeneration(@RequestParam(defaultValue = "Explain Spring AI in two sentences") String message) {
        String content = this.defaultChatClient.prompt()
                .user(message)
                .call()
                .content();
        return Map.of("completion", content);
    }

    /**
     * 2. Prompt Overloads: prompt(String) vs prompt(Prompt)
     * Endpoint: GET /api/spring-ai/basic/overloads?mode=string
     */
    @GetMapping("/overloads")
    public Map<String, String> promptOverloads(
            @RequestParam(defaultValue = "string") String mode,
            @RequestParam(defaultValue = "What is the capital of Vietnam?") String input) {

        String response;
        if ("prompt-object".equalsIgnoreCase(mode)) {
            // Using prompt(Prompt prompt) overload
            Prompt promptObj = new Prompt(input);
            response = this.defaultChatClient.prompt(promptObj).call().content();
        } else {
            // Using prompt(String content) convenience overload
            response = this.defaultChatClient.prompt(input).call().content();
        }

        return Map.of("mode", mode, "response", response);
    }

    /**
     * 3. Prompt Template with runtime parameters & Resource template
     * Endpoint: GET /api/spring-ai/basic/template?incidentId=INC-99&component=Database&errorMessage=ConnectionTimeout
     */
    @GetMapping("/template")
    public Map<String, String> templateWithParameters(
            @RequestParam(defaultValue = "INC-8821") String incidentId,
            @RequestParam(defaultValue = "PostgreSQL-Cluster") String component,
            @RequestParam(defaultValue = "Connection pool exhausted (max 50 connections)") String errorMessage) {

        String response = this.defaultChatClient.prompt()
                .user(u -> u.text(technicalAnalysisResource)
                        .param("incidentId", incidentId)
                        .param("component", component)
                        .param("errorMessage", errorMessage))
                .call()
                .content();

        return Map.of("analysis", response);
    }

    /**
     * 4. Custom TemplateRenderer with '<' and '>' delimiters
     * Endpoint: GET /api/spring-ai/basic/custom-delimiters?category=Electronics
     */
    @GetMapping("/custom-delimiters")
    public Map<String, String> customDelimiters(@RequestParam(defaultValue = "Cloud Computing") String category) {
        // Delimiters are '<' and '>' so JSON '{}' syntax in the prompt does not collide with variables!
        String response = this.customDelimiterChatClient.prompt()
                .user(u -> u.text("""
                        Please recommend 3 key technologies for the category <category>.
                        Format note: return output clearly.
                        """)
                        .param("category", category))
                .call()
                .content();

        return Map.of("category", category, "recommendations", response);
    }

    /**
     * 5. Message Metadata (User and System)
     * Endpoint: GET /api/spring-ai/basic/metadata?userId=usr-789&sessionId=sess-123
     */
    @GetMapping("/metadata")
    public Map<String, Object> messageMetadata(
            @RequestParam(defaultValue = "usr-789") String userId,
            @RequestParam(defaultValue = "sess-123") String sessionId,
            @RequestParam(defaultValue = "What are the advantages of Java 25?") String message) {

        String response = this.defaultChatClient.prompt()
                .system(s -> s.text("You are a technical consultant.")
                        .metadata("auditId", "audit-" + System.currentTimeMillis())
                        .metadata("department", "enterprise-architecture"))
                .user(u -> u.text(message)
                        .metadata("userId", userId)
                        .metadata("sessionId", sessionId)
                        .metadata("priority", "HIGH"))
                .call()
                .content();

        return Map.of(
                "userId", userId,
                "sessionId", sessionId,
                "response", response
        );
    }

    /**
     * 6. Default System Text with parameters (Pirate / Persona voice)
     * Endpoint: GET /api/spring-ai/basic/persona?voice=Sherlock Holmes&message=Who took my coffee?
     */
    @GetMapping("/persona")
    public Map<String, String> personaVoice(
            @RequestParam(defaultValue = "Captain Jack Sparrow") String voice,
            @RequestParam(defaultValue = "Where is the nearest treasure island?") String message) {

        String response = this.pirateChatClient.prompt()
                .system(sp -> sp.param("voice", voice))
                .user(message)
                .call()
                .content();

        return Map.of("voice", voice, "completion", response);
    }

    /**
     * 7. Mutating ChatClient: create derivative client on-the-fly
     * Endpoint: GET /api/spring-ai/basic/mutate?extraInstruction=Answer in French
     */
    @GetMapping("/mutate")
    public Map<String, String> mutateClient(
            @RequestParam(defaultValue = "Respond strictly in French") String extraInstruction,
            @RequestParam(defaultValue = "What is artificial intelligence?") String message) {

        // Use mutate() to derive a new ChatClient with an additional default system instruction
        ChatClient derivedClient = this.defaultChatClient.mutate()
                .defaultSystem(extraInstruction)
                .build();

        String response = derivedClient.prompt()
                .user(message)
                .call()
                .content();

        return Map.of(
                "extraInstruction", extraInstruction,
                "originalClientUnchanged", "true",
                "response", response
        );
    }

    /**
     * 8. Multi-Model Selection on Groq: fast (openai/gpt-oss-20b) vs reasoning (openai/gpt-oss-120b)
     * Demonstrates dynamic routing between different Groq models.
     * Endpoint: GET /api/spring-ai/basic/multi-model?model=fast&message=Hello
     */
    @GetMapping("/multi-model")
    public Map<String, String> multiModelSelection(
            @RequestParam(defaultValue = "fast") String model,
            @RequestParam(defaultValue = "Compare quicksort vs mergesort briefly") String message) {

        ChatClient selectedClient = "fast".equalsIgnoreCase(model) ? this.fastGroqChatClient : this.reasoningGroqChatClient;
        String modelName = "fast".equalsIgnoreCase(model) ? "openai/gpt-oss-20b (Groq Ultra-Fast)" : "openai/gpt-oss-120b (Groq Reasoning)";

        String response = selectedClient.prompt()
                .user(message)
                .call()
                .content();

        return Map.of(
                "selectedModel", modelName,
                "response", response
        );
    }
}
