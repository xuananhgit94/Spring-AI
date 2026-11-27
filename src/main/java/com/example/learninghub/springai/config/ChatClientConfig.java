package com.example.learninghub.springai.config;

import com.example.learninghub.springai.advisors.ExecutionTimeLoggingAdvisor;
import com.example.learninghub.springai.tools.CustomerServiceTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.template.st.StTemplateRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;

import java.util.List;

/**
 * Main configuration demonstrating various ways to configure ChatClient beans
 * using prototype-scoped ChatClient.Builder, default systems, template renderers,
 * tools, advisors, and conversational session memory.
 */
@Configuration
public class ChatClientConfig {

    /** How many of the most recent messages are replayed to the model on each turn. */
    public static final int MEMORY_WINDOW = 20;

    @Value("classpath:spring-ai/prompts/support-system-prompt.st")
    private Resource supportSystemPromptResource;

    /**
     * Session memory (replaces the ChatMemory API deprecated in Spring AI 2.1.0).
     * A session keeps the whole conversation as an append-only event log; the in-memory
     * repository is for demos and tests, so sessions are lost on restart.
     */
    @Bean
    public SessionService sessionService() {
        return DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();
    }

    /**
     * The session advisors (turn recording + memory). The log keeps everything, but only the
     * last {@link #MEMORY_WINDOW} messages are put into the prompt.
     */
    public static List<Advisor> sessionAdvisors(SessionService sessionService) {
        return SessionAdvisors.builder(sessionService)
                .memory(m -> m.eventFilter(EventFilter.lastN(MEMORY_WINDOW)))
                .build();
    }

    /**
     * Primary default ChatClient configured with enterprise default system prompt,
     * message metadata, and execution time logging advisor.
     */
    @Bean
    @Primary
    public ChatClient defaultChatClient(ChatClient.Builder builder, ExecutionTimeLoggingAdvisor executionTimeAdvisor) {
        return builder
                .defaultSystem(s -> s.text("You are a helpful and intelligent AI Enterprise Assistant.")
                        .metadata("systemRole", "general-assistant")
                        .metadata("version", "1.0"))
                .defaultUser(u -> u.text("Hello")
                        .metadata("clientType", "web-portal"))
                .defaultAdvisors(
                        new SimpleLoggerAdvisor(),
                        executionTimeAdvisor
                )
                .build();
    }

    /**
     * Demonstrates Default System Text with runtime parameter placeholder {voice}.
     * As seen in the official documentation example.
     */
    @Bean(name = "pirateChatClient")
    public ChatClient pirateChatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem("You are a friendly chat bot that answers question in the voice of a {voice}")
                .build();
    }

    /**
     * Demonstrates custom TemplateRenderer using '<' and '>' delimiters
     * to prevent template syntax collision when prompt text contains JSON '{...}'.
     */
    @Bean(name = "customDelimiterChatClient")
    public ChatClient customDelimiterChatClient(ChatClient.Builder builder) {
        return builder
                .defaultTemplateRenderer(StTemplateRenderer.builder()
                        .startDelimiterToken('<')
                        .endDelimiterToken('>')
                        .build())
                .build();
    }

    /**
     * Demonstrates pre-wiring default tools (CustomerServiceTools) and session memory
     * directly at the ChatClient bean definition level.
     */
    @Bean(name = "customerSupportChatClient")
    public ChatClient customerSupportChatClient(
            ChatClient.Builder builder,
            CustomerServiceTools customerServiceTools,
            SessionService sessionService) {
        return builder
                .defaultSystem(s -> s.text(supportSystemPromptResource)
                        .param("companyName", "Spring AI Enterprise Store")
                        .param("tone", "friendly"))
                .defaultTools(customerServiceTools)
                .defaultAdvisors(sessionAdvisors(sessionService))
                .build();
    }
}
