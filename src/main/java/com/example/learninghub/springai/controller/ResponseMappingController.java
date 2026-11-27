package com.example.learninghub.springai.controller;

import com.example.learninghub.springai.model.ProductRecommendation;
import com.example.learninghub.springai.model.SupportTicketResolution;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller 2: ChatClient Responses & Structured Output Mapping
 * Demonstrates:
 * 1. ChatResponse: Reading rich metadata, generations, and token usage (promptTokens, generationTokens)
 * 2. ChatClientResponse: Accessing ChatResponse + ChatClient execution context
 * 3. entity(Class<T>): Single Record mapping (SupportTicketResolution)
 * 4. entity(ParameterizedTypeReference<List<T>>): Generic List collection mapping (List<ProductRecommendation>)
 * 5. EntityParamSpec: Reliable structured output with validateSchema() and useProviderStructuredOutput()
 * 6. responseEntity(Class<T>): Accessing BOTH model metadata/token counts AND the mapped Java entity
 */
@RestController
@RequestMapping("/response")
public class ResponseMappingController {

    private final ChatClient chatClient;

    public ResponseMappingController(ChatClient defaultChatClient) {
        this.chatClient = defaultChatClient;
    }

    /**
     * 1. ChatResponse with token usage metrics
     * Endpoint: GET /api/spring-ai/response/metadata?prompt=Tell me a short fun fact
     */
    @GetMapping("/metadata")
    public Map<String, Object> getChatResponseMetadata(@RequestParam(defaultValue = "Tell me a short fun fact about space") String prompt) {
        ChatResponse chatResponse = this.chatClient.prompt()
                .user(prompt)
                .call()
                .chatResponse();

        String answer = (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null)
                ? chatResponse.getResult().getOutput().getText()
                : "No response";

        var usage = chatResponse.getMetadata().getUsage();

        return Map.of(
                "answer", answer,
                "finishReason", chatResponse.getResult().getMetadata().getFinishReason(),
                "promptTokens", usage.getPromptTokens(),
                "completionTokens", usage.getCompletionTokens(),
                "totalTokens", usage.getTotalTokens()
        );
    }

    /**
     * 2. ChatClientResponse: ChatResponse + execution context
     * Endpoint: GET /api/spring-ai/response/client-response
     */
    @GetMapping("/client-response")
    public Map<String, Object> getChatClientResponse(@RequestParam(defaultValue = "Summarize the history of Java in 3 bullet points") String prompt) {
        ChatClientResponse clientResponse = this.chatClient.prompt()
                .user(prompt)
                .call()
                .chatClientResponse();

        ChatResponse chatResponse = clientResponse.chatResponse();
        Map<String, Object> context = clientResponse.context();

        return Map.of(
                "content", chatResponse.getResult().getOutput().getText(),
                "contextKeys", context.keySet()
        );
    }

    /**
     * 3. entity(Class<T>): Mapping LLM output to a single Java Record
     * Endpoint: GET /api/spring-ai/response/entity-single?ticketId=TCK-101
     */
    @GetMapping("/entity-single")
    public SupportTicketResolution getSingleEntity(
            @RequestParam(defaultValue = "TCK-101") String ticketId,
            @RequestParam(defaultValue = "User cannot reset password via SMS code. Phone number carrier returns 504.") String customerComplaint) {

        return this.chatClient.prompt()
                .system("You are an IT Support triage manager. Classify the customer complaint and generate an action plan.")
                .user(u -> u.text("""
                        Analyze customer ticket:
                        Ticket ID: {ticketId}
                        Complaint: {customerComplaint}
                        """)
                        .param("ticketId", ticketId)
                        .param("customerComplaint", customerComplaint))
                .call()
                .entity(SupportTicketResolution.class);
    }

    /**
     * 4. entity(ParameterizedTypeReference<List<T>>): Mapping to a generic collection of records
     * Endpoint: GET /api/spring-ai/response/entity-list?budget=1500&category=Gaming
     */
    @GetMapping("/entity-list")
    public List<ProductRecommendation> getEntityList(
            @RequestParam(defaultValue = "1500") double budget,
            @RequestParam(defaultValue = "Gaming Laptops") String category) {

        return this.chatClient.prompt()
                .system("You are a professional e-commerce product advisor.")
                .user(u -> u.text("Generate a list of 3 top recommended products for category: {category} within budget: ${budget}")
                        .param("category", category)
                        .param("budget", budget))
                .call()
                .entity(new ParameterizedTypeReference<List<ProductRecommendation>>() {});
    }

    /**
     * 5. EntityParamSpec: validateSchema() and useProviderStructuredOutput()
     * Endpoint: GET /api/spring-ai/response/entity-specs?ticketId=TCK-505
     */
    @GetMapping("/entity-specs")
    public SupportTicketResolution getEntityWithSpecs(
            @RequestParam(defaultValue = "TCK-505") String ticketId,
            @RequestParam(defaultValue = "Payment failed on checkout step. Gateway reported INVALID_PAYMENT_NONCE.") String issue) {

        return this.chatClient.prompt()
                .system("You are an automated fintech support processor.")
                .user(u -> u.text("Process support ticket ID {ticketId}: {issue}")
                        .param("ticketId", ticketId)
                        .param("issue", issue))
                .call()
                .entity(SupportTicketResolution.class, spec -> spec
                        .useProviderStructuredOutput()
                        .validateSchema());
    }

    /**
     * 6. responseEntity(Class<T>): Return BOTH ChatResponse metadata AND typed Entity
     * Endpoint: GET /api/spring-ai/response/response-entity?ticketId=TCK-777
     */
    @GetMapping("/response-entity")
    public Map<String, Object> getResponseEntity(
            @RequestParam(defaultValue = "TCK-777") String ticketId,
            @RequestParam(defaultValue = "Order delivered with wrong color variant. Customer wants exchange.") String inquiry) {

        org.springframework.ai.chat.client.ResponseEntity<ChatResponse, SupportTicketResolution> responseEntity =
                this.chatClient.prompt()
                        .system("Analyze and resolve the retail ticket.")
                        .user(u -> u.text("Ticket {ticketId}: {inquiry}")
                                .param("ticketId", ticketId)
                                .param("inquiry", inquiry))
                        .call()
                        .responseEntity(SupportTicketResolution.class);

        ChatResponse response = responseEntity.response();
        SupportTicketResolution ticket = responseEntity.entity();

        return Map.of(
                "tokenUsage", response.getMetadata().getUsage(),
                "model", response.getMetadata().getModel(),
                "ticket", ticket
        );
    }
}
