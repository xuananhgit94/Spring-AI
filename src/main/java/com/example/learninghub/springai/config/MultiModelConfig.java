package com.example.learninghub.springai.config;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.observation.AdvisorObservationConvention;
import org.springframework.ai.chat.client.observation.ChatClientObservationConvention;
import org.springframework.ai.model.chat.client.autoconfigure.ChatClientBuilderConfigurer;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * Demonstrates the pattern from documentation for "ChatClients for Different Model Types".
 * In Groq ecosystem, we configure:
 * 1. fastGroqChatClient (openai/gpt-oss-20b, low reasoning effort): Ultra-fast response, low latency
 * 2. reasoningGroqChatClient (openai/gpt-oss-120b, high reasoning effort): Complex reasoning, coding, deep extraction
 *
 * Using ChatClientBuilderConfigurer preserves:
 * - Registered ChatClientBuilderCustomizers
 * - Micrometer Observability & Tracing conventions
 * - Auto-configured ToolCallingAdvisor builders
 */
@Configuration
public class MultiModelConfig {

    /**
     * Specialized Groq Client using openai/gpt-oss-20b (low reasoning effort) for blazing-fast responses.
     */
    @Bean(name = "fastGroqChatClient")
    public ChatClient fastGroqChatClient(
            OpenAiChatModel chatModel,
            ChatClientBuilderConfigurer configurer,
            ObjectProvider<ObservationRegistry> observationRegistry,
            ObjectProvider<ChatClientObservationConvention> chatClientObservationConvention,
            ObjectProvider<AdvisorObservationConvention> advisorObservationConvention,
            ObjectProvider<ToolCallingAdvisor.Builder<?>> toolCallingAdvisorBuilder) {

        ChatClient.Builder builder = ChatClient.builder(
                chatModel,
                observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP),
                chatClientObservationConvention.getIfUnique(),
                advisorObservationConvention.getIfUnique(),
                toolCallingAdvisorBuilder.getIfAvailable()
        );

        return configurer.configure(builder)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("openai/gpt-oss-20b")
                        .reasoningEffort("low")
                        .temperature(0.3)
                        .extraBody(Map.of("include_reasoning", false)))
                .defaultSystem("You are a high-speed customer triage assistant powered by Groq GPT-OSS 20B.")
                .build();
    }

    /**
     * Specialized Groq Client using openai/gpt-oss-120b (high reasoning effort) for complex reasoning tasks.
     */
    @Bean(name = "reasoningGroqChatClient")
    public ChatClient reasoningGroqChatClient(
            OpenAiChatModel chatModel,
            ChatClientBuilderConfigurer configurer,
            ObjectProvider<ObservationRegistry> observationRegistry,
            ObjectProvider<ChatClientObservationConvention> chatClientObservationConvention,
            ObjectProvider<AdvisorObservationConvention> advisorObservationConvention,
            ObjectProvider<ToolCallingAdvisor.Builder<?>> toolCallingAdvisorBuilder) {

        ChatClient.Builder builder = ChatClient.builder(
                chatModel,
                observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP),
                chatClientObservationConvention.getIfUnique(),
                advisorObservationConvention.getIfUnique(),
                toolCallingAdvisorBuilder.getIfAvailable()
        );

        return configurer.configure(builder)
                .defaultOptions(OpenAiChatOptions.builder()
                        .model("openai/gpt-oss-120b")
                        .reasoningEffort("high")
                        .temperature(0.7)
                        .extraBody(Map.of("include_reasoning", false)))
                .defaultSystem("You are an advanced mathematical, architectural, and reasoning specialist powered by Groq GPT-OSS 120B.")
                .build();
    }
}
