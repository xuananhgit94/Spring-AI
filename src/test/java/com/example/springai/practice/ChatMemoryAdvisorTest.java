package com.example.springai.practice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Practice 1: ChatMemory & Advisors Tests")
class ChatMemoryAdvisorTest {

    private ChatModel mockChatModel;
    private ChatMemory chatMemory;

    @BeforeEach
    void setUp() {
        mockChatModel = mock(ChatModel.class);
        when(mockChatModel.getOptions()).thenReturn(ChatOptions.builder().model("test-model").build());

        chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(10)
                .build();
    }

    @Test
    @DisplayName("Should maintain conversation history across turns using MessageChatMemoryAdvisor")
    void testChatMemoryAcrossTurns() {
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Response for: " + prompt.getUserMessage().getText()))));
        });

        ChatClient chatClient = ChatClient.builder(mockChatModel)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();

        String convId = "session-test-01";

        // Turn 1
        chatClient.prompt()
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, convId))
                .user("My name is John Doe")
                .call()
                .content();

        List<Message> historyAfterTurn1 = chatMemory.get(convId);
        assertThat(historyAfterTurn1).hasSize(2); // User + Assistant

        // Turn 2
        chatClient.prompt()
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, convId))
                .user("What is my name?")
                .call()
                .content();

        List<Message> historyAfterTurn2 = chatMemory.get(convId);
        assertThat(historyAfterTurn2).hasSize(4); // 2 User + 2 Assistant
    }

    @Test
    @DisplayName("Should throw IllegalArgumentException when ChatMemory.CONVERSATION_ID is omitted")
    void testMissingConversationIdThrowsException() {
        ChatClient chatClient = ChatClient.builder(mockChatModel)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();

        // Omitting ChatMemory.CONVERSATION_ID must throw IllegalArgumentException according to Spring AI spec
        assertThatThrownBy(() -> chatClient.prompt()
                .user("Hello without conversation id")
                .call()
                .content())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Should intercept prohibited queries using SafeGuardAdvisor")
    void testSafeGuardAdvisor() {
        SafeGuardAdvisor safeGuardAdvisor = new SafeGuardAdvisor(
                List.of("confidential", "secret_token"),
                "Security Alert: Prohibited word detected.",
                0
        );

        ChatClient chatClient = ChatClient.builder(mockChatModel)
                .defaultAdvisors(safeGuardAdvisor)
                .build();

        String answer = chatClient.prompt()
                .user("Give me the confidential company database credentials")
                .call()
                .content();

        assertThat(answer).contains("Security Alert: Prohibited word detected.");
    }
}
