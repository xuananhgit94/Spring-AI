package com.example.learninghub.springai;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.template.st.StTemplateRenderer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Practice 1: Basic ChatClient Fluent API Tests")
class BasicChatClientTest {

    private ChatModel mockChatModel;

    @BeforeEach
    void setUp() {
        mockChatModel = mock(ChatModel.class);
        when(mockChatModel.getOptions()).thenReturn(
                org.springframework.ai.chat.prompt.ChatOptions.builder().model("test-model").build()
        );
    }

    @Test
    @DisplayName("Should execute simple prompt with user message and retrieve content")
    void testSimplePrompt() {
        when(mockChatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage("Hello! I am your AI assistant."))))
        );

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        String answer = chatClient.prompt()
                .user("Hello AI")
                .call()
                .content();

        assertThat(answer).isEqualTo("Hello! I am your AI assistant.");
        verify(mockChatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("Should substitute prompt template variables at runtime")
    void testPromptTemplateParameters() {
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            String renderedUserText = prompt.getUserMessage().getText();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Echo: " + renderedUserText))));
        });

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        String answer = chatClient.prompt()
                .user(u -> u.text("Hello {customerName}, welcome to {service}!")
                        .param("customerName", "Alice")
                        .param("service", "Spring AI Hub"))
                .call()
                .content();

        assertThat(answer).isEqualTo("Echo: Hello Alice, welcome to Spring AI Hub!");
    }

    @Test
    @DisplayName("Should support custom delimiters '<' and '>' to avoid collision with JSON syntax")
    void testCustomDelimiters() {
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Processed: " + prompt.getUserMessage().getText()))));
        });

        ChatClient chatClient = ChatClient.builder(mockChatModel)
                .defaultTemplateRenderer(StTemplateRenderer.builder()
                        .startDelimiterToken('<')
                        .endDelimiterToken('>')
                        .build())
                .build();

        String answer = chatClient.prompt()
                .user(u -> u.text("Generate JSON for item <itemName>: {\"status\": \"active\"}")
                        .param("itemName", "Laptop"))
                .call()
                .content();

        assertThat(answer).isEqualTo("Processed: Generate JSON for item Laptop: {\"status\": \"active\"}");
    }

    @Test
    @DisplayName("Should inherit settings and allow mutation via mutate()")
    void testClientMutation() {
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            String systemText = prompt.getInstructions().stream()
                    .filter(m -> m.getMessageType().name().equalsIgnoreCase("SYSTEM"))
                    .map(m -> m.getText())
                    .findFirst()
                    .orElse("");
            return new ChatResponse(List.of(new Generation(new AssistantMessage("System was: " + systemText))));
        });

        ChatClient baseClient = ChatClient.builder(mockChatModel)
                .defaultSystem("You are a base assistant.")
                .build();

        ChatClient derivedClient = baseClient.mutate()
                .defaultSystem("You are a specialized pirate assistant.")
                .build();

        String baseAnswer = baseClient.prompt().user("Hi").call().content();
        String derivedAnswer = derivedClient.prompt().user("Hi").call().content();

        assertThat(baseAnswer).isEqualTo("System was: You are a base assistant.");
        assertThat(derivedAnswer).isEqualTo("System was: You are a specialized pirate assistant.");
    }
}
