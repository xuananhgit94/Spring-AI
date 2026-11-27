package com.example.learninghub.springai;

import com.example.learninghub.springai.config.ChatClientConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Practice 1: Session Memory & Advisors Tests")
class ChatMemoryAdvisorTest {

    private ChatModel mockChatModel;
    private SessionService sessionService;
    private final List<Prompt> sentPrompts = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mockChatModel = mock(ChatModel.class);
        when(mockChatModel.getOptions()).thenReturn(ChatOptions.builder().model("test-model").build());
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            sentPrompts.add(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Response for: " + prompt.getUserMessage().getText()))));
        });

        sessionService = DefaultSessionService.builder()
                .sessionRepository(InMemorySessionRepository.builder().build())
                .build();
    }

    private ChatClient memoryClient() {
        return ChatClient.builder(mockChatModel)
                .defaultAdvisors(ChatClientConfig.sessionAdvisors(sessionService))
                .build();
    }

    @Test
    @DisplayName("Should keep conversation history across turns and replay it to the model")
    void testSessionMemoryAcrossTurns() {
        ChatClient chatClient = memoryClient();
        String sessionId = "session-test-01";

        chatClient.prompt().advisors(SessionAdvisors.session(sessionId)).user("My name is John Doe").call().content();
        assertThat(sessionService.getActiveMessages(sessionId)).hasSize(2); // User + Assistant

        chatClient.prompt().advisors(SessionAdvisors.session(sessionId)).user("What is my name?").call().content();
        assertThat(sessionService.getActiveMessages(sessionId)).hasSize(4); // 2 User + 2 Assistant

        // The second prompt must carry the first turn, otherwise the model could not "remember"
        List<String> secondPromptTexts = sentPrompts.get(1).getInstructions().stream().map(Message::getText).toList();
        assertThat(secondPromptTexts).contains("My name is John Doe", "What is my name?");
    }

    @Test
    @DisplayName("Should store the whole log but only replay the last MEMORY_WINDOW messages to the model")
    void testPromptWindow() {
        ChatClient chatClient = memoryClient();
        String sessionId = "session-window";
        int turns = 15; // 30 stored messages, more than the window of 20

        for (int i = 1; i <= turns; i++) {
            chatClient.prompt().advisors(SessionAdvisors.session(sessionId)).user("Message " + i).call().content();
        }

        assertThat(sessionService.getActiveMessages(sessionId)).hasSize(turns * 2);

        long replayed = sentPrompts.getLast().getInstructions().stream()
                .filter(m -> m.getMessageType() == MessageType.USER || m.getMessageType() == MessageType.ASSISTANT)
                .count();
        assertThat(replayed).isLessThanOrEqualTo(ChatClientConfig.MEMORY_WINDOW + 1); // window + the new question
        assertThat(sentPrompts.getLast().getUserMessage().getText()).isEqualTo("Message " + turns);
    }

    @Test
    @DisplayName("Should fail when the session id is omitted: there is no shared default session")
    void testMissingSessionIdThrowsException() {
        ChatClient chatClient = memoryClient();

        assertThatThrownBy(() -> chatClient.prompt()
                .user("Hello without session id")
                .call()
                .content())
                // Session memory throws IllegalStateException (the old ChatMemory API threw IllegalArgumentException)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No session ID found");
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
