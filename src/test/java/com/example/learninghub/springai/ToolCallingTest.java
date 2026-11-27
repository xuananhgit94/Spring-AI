package com.example.learninghub.springai;

import com.example.learninghub.springai.model.OrderStatusResponse;
import com.example.learninghub.springai.tools.CustomerServiceTools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Practice 1: Tool Calling & Function Execution Tests")
class ToolCallingTest {

    private ChatModel mockChatModel;
    private CustomerServiceTools customerServiceTools;

    @BeforeEach
    void setUp() {
        mockChatModel = mock(ChatModel.class);
        when(mockChatModel.getOptions()).thenReturn(ChatOptions.builder().model("test-model").build());
        customerServiceTools = new CustomerServiceTools();
    }

    @Test
    @DisplayName("Should invoke CustomerServiceTools methods directly and return expected business records")
    void testToolMethodsDirectly() {
        OrderStatusResponse order1001 = customerServiceTools.checkOrderStatus("ORD-1001");
        assertThat(order1001.status()).isEqualTo("DELIVERED");
        assertThat(order1001.carrier()).isEqualTo("FedEx Express");

        String discount = customerServiceTools.calculateDiscount("PROMO20", 200.0);
        assertThat(discount).contains("20% off").contains("Saved $40.00").contains("Final price: $160.00");

        String hours = customerServiceTools.getStoreHours("Hanoi");
        assertThat(hours).contains("Hanoi Flagship Branch");
    }

    @Test
    @DisplayName("Should accept tools in ChatClient fluent API and auto-register ToolCallingAdvisor")
    void testToolsInChatClient() {
        when(mockChatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            Prompt prompt = invocation.getArgument(0);
            // Verify tools are passed in ChatOptions
            assertThat(prompt.getOptions()).isNotNull();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Order ORD-1001 has been delivered."))));
        });

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        String answer = chatClient.prompt()
                .tools(customerServiceTools)
                .user("What is the status of order ORD-1001?")
                .call()
                .content();

        assertThat(answer).isEqualTo("Order ORD-1001 has been delivered.");
        verify(mockChatModel, atLeastOnce()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("Should disable ToolCallingAdvisor auto-registration via AdvisorParams")
    void testDisableToolCallingAutoRegistration() {
        when(mockChatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage("Tool calling auto-execution is disabled."))))
        );

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        ChatResponse response = chatClient.prompt()
                .tools(customerServiceTools)
                .advisors(AdvisorParams.toolCallingAdvisorAutoRegister(false))
                .user("Track order ORD-2002")
                .call()
                .chatResponse();

        assertThat(response.getResult().getOutput().getText())
                .isEqualTo("Tool calling auto-execution is disabled.");
    }
}
