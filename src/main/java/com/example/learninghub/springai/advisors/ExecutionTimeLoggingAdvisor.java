package com.example.learninghub.springai.advisors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * Custom Advisor demonstrating the Spring AI Advisor Interceptor Pattern.
 * Implements BaseAdvisor (handling both CallAdvisor and StreamAdvisor seamlessly).
 * Measures execution latency and inspects request metadata (e.g., userId, sessionId).
 */
@Component
public class ExecutionTimeLoggingAdvisor implements BaseAdvisor {

    private static final Logger log = LoggerFactory.getLogger(ExecutionTimeLoggingAdvisor.class);
    private static final String START_TIME_KEY = "advisor_start_time_ms";

    @Override
    public String getName() {
        return "ExecutionTimeLoggingAdvisor";
    }

    @Override
    public int getOrder() {
        // Run before tool calling advisor or logger
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        long startTime = System.currentTimeMillis();
        var userMessage = request.prompt().getUserMessage();
        String userText = (userMessage != null && userMessage.getText() != null) ? userMessage.getText() : "";
        log.info("[Advisor:Before] Intercepting ChatClientRequest. Prompt message count: {}. UserMessage length: {}",
                request.prompt().getInstructions().size(),
                userText.length());
        // Full prompt content only at DEBUG level, to avoid leaking user data into normal logs
        log.debug("[Advisor:Before] UserMessage: '{}'", userText);

        // We can attach custom execution attributes to the request context
        request.context().put(START_TIME_KEY, startTime);
        return request;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        Object startTimeObj = response.context().get(START_TIME_KEY);
        long duration = (startTimeObj instanceof Long startTime) ? (System.currentTimeMillis() - startTime) : -1;

        log.info("[Advisor:After] LLM Call completed in {} ms. Finish reason: {}",
                duration,
                (response.chatResponse() != null && response.chatResponse().getResult() != null)
                        ? response.chatResponse().getResult().getMetadata().getFinishReason()
                        : "UNKNOWN");

        return response;
    }
}
