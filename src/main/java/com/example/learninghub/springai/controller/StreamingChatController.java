package com.example.learninghub.springai.controller;

import com.example.learninghub.springai.model.ProductRecommendation;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Controller 3: Reactive Streaming Responses
 * Demonstrates:
 * 1. Flux<String> stream().content() over Server-Sent Events (SSE)
 * 2. Flux<ChatResponse> stream().chatResponse() with real-time generation chunks
 * 3. Flux<ChatClientResponse> stream().chatClientResponse()
 * 4. Stream aggregation into typed Java Entities using BeanOutputConverter as documented in the manual
 */
@RestController
@RequestMapping("/stream")
public class StreamingChatController {

    private final ChatClient chatClient;

    public StreamingChatController(ChatClient defaultChatClient) {
        this.chatClient = defaultChatClient;
    }

    /**
     * 1. Asynchronous Text Streaming via Server-Sent Events (SSE)
     * Each token is wrapped as {"text": "..."}: SSE clients strip one leading space after "data:",
     * so raw tokens such as " world" would lose their spaces.
     * Endpoint: GET /api/spring-ai/stream/text?prompt=Write a haiku about Java 25
     */
    @GetMapping(value = "/text", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<Map<String, String>> streamText(@RequestParam(defaultValue = "Write an essay about the benefits of Virtual Threads and Java 25") String prompt) {
        return this.chatClient.prompt()
                .user(prompt)
                .stream()
                .content()
                .map(token -> Map.of("text", token));
    }

    /**
     * 2. Stream ChatResponse objects containing generation metadata
     * Endpoint: GET /api/spring-ai/stream/chat-response?prompt=Tell me a joke
     */
    @GetMapping(value = "/chat-response", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ChatResponse> streamChatResponse(@RequestParam(defaultValue = "Tell me a programmer joke") String prompt) {
        return this.chatClient.prompt()
                .user(prompt)
                .stream()
                .chatResponse();
    }

    /**
     * 3. Stream ChatClientResponse
     * Endpoint: GET /api/spring-ai/stream/client-response?prompt=Explain AI
     */
    @GetMapping(value = "/client-response", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ChatClientResponse> streamClientResponse(@RequestParam(defaultValue = "Explain Spring AI in 3 points") String prompt) {
        return this.chatClient.prompt()
                .user(prompt)
                .stream()
                .chatClientResponse();
    }

    /**
     * 4. Converting a Reactive Stream into a Java Entity via BeanOutputConverter
     * (Pattern shown in official Spring AI documentation)
     * Endpoint: GET /api/spring-ai/stream/aggregated-entity?category=Smartphones
     */
    @GetMapping("/aggregated-entity")
    public Map<String, Object> streamAggregatedEntity(@RequestParam(defaultValue = "Smartphones") String category) {
        var converter = new BeanOutputConverter<>(new ParameterizedTypeReference<List<ProductRecommendation>>() {});

        Flux<String> flux = this.chatClient.prompt()
                .user(u -> u.text("""
                        Generate 3 top product recommendations for category: {category}.
                        {format}
                        """)
                        .param("category", category)
                        .param("format", converter.getFormat()))
                .stream()
                .content();

        // Aggregate chunks asynchronously, collect list, block and parse
        List<String> chunks = flux.collectList().block();
        String aggregatedContent = (chunks != null) ? String.join("", chunks) : "";

        List<ProductRecommendation> recommendations = converter.convert(aggregatedContent);

        return Map.of(
                "category", category,
                "rawAggregatedLength", aggregatedContent.length(),
                "recommendations", recommendations
        );
    }
}
