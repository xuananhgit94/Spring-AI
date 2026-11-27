package com.example.springai.practice.config;

import com.example.springai.practice.advisors.ExecutionTimeLoggingAdvisor;
import com.example.springai.practice.tools.CustomerServiceTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.template.st.StTemplateRenderer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.Resource;

/**
 * Main configuration demonstrating various ways to configure ChatClient beans
 * using prototype-scoped ChatClient.Builder, default systems, template renderers,
 * tools, advisors, and conversational chat memory.
 */
@Configuration
public class ChatClientConfig {

    @Value("classpath:prompts/support-system-prompt.st")
    private Resource supportSystemPromptResource;

    /**
     * In-memory conversational memory maintaining a sliding window of recent messages.
     * Preserves system messages while evicting older user/assistant messages.
     */
    @Bean
    public ChatMemory chatMemory() {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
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
     * Demonstrates pre-wiring default tools (CustomerServiceTools) and ChatMemory
     * directly at the ChatClient bean definition level.
     */
    @Bean(name = "customerSupportChatClient")
    public ChatClient customerSupportChatClient(
            ChatClient.Builder builder,
            CustomerServiceTools customerServiceTools,
            ChatMemory chatMemory) {
        return builder
                .defaultSystem(s -> s.text(supportSystemPromptResource)
                        .param("companyName", "Spring AI Enterprise Store")
                        .param("tone", "friendly"))
                .defaultTools(customerServiceTools)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }
}
