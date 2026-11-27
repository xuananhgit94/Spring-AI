package com.example.learninghub.springai;

import com.example.learninghub.springai.model.ProductRecommendation;
import com.example.learninghub.springai.model.SupportTicketResolution;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.ParameterizedTypeReference;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Practice 1: Response Mapping & Structured Output Tests")
class ResponseMappingTest {

    private ChatModel mockChatModel;

    @BeforeEach
    void setUp() {
        mockChatModel = mock(ChatModel.class);
        when(mockChatModel.getOptions()).thenReturn(ChatOptions.builder().model("test-model").build());
    }

    @Test
    @DisplayName("Should parse and map single Java Record via entity(Class<T>)")
    void testSingleEntityMapping() {
        String jsonOutput = """
                {
                    "ticketId": "TCK-101",
                    "issueCategory": "NETWORK",
                    "priority": "HIGH",
                    "summary": "Gateway 504 timeout on checkout",
                    "actionItems": ["Restart gateway pod", "Check Redis latency"],
                    "assignedDepartment": "INFRA"
                }
                """;

        when(mockChatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(jsonOutput))))
        );

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        SupportTicketResolution ticket = chatClient.prompt()
                .user("Analyze incident")
                .call()
                .entity(SupportTicketResolution.class);

        assertThat(ticket).isNotNull();
        assertThat(ticket.ticketId()).isEqualTo("TCK-101");
        assertThat(ticket.issueCategory()).isEqualTo("NETWORK");
        assertThat(ticket.priority()).isEqualTo("HIGH");
        assertThat(ticket.actionItems()).containsExactly("Restart gateway pod", "Check Redis latency");
        assertThat(ticket.assignedDepartment()).isEqualTo("INFRA");
    }

    @Test
    @DisplayName("Should map generic collection via entity(ParameterizedTypeReference<List<T>>)")
    void testGenericListEntityMapping() {
        String jsonOutput = """
                [
                    {
                        "productId": "PRD-01",
                        "name": "Mechanical Keyboard",
                        "category": "Peripherals",
                        "price": 129.99,
                        "keyFeatures": ["Hot-swappable", "RGB", "Wireless 2.4G"],
                        "recommendationReason": "Excellent tactile feedback"
                    },
                    {
                        "productId": "PRD-02",
                        "name": "Ergonomic Mouse",
                        "category": "Peripherals",
                        "price": 79.50,
                        "keyFeatures": ["Vertical grip", "USB-C fast charge"],
                        "recommendationReason": "Prevents wrist strain"
                    }
                ]
                """;

        when(mockChatModel.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(jsonOutput))))
        );

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        List<ProductRecommendation> products = chatClient.prompt()
                .user("Recommend peripherals")
                .call()
                .entity(new ParameterizedTypeReference<List<ProductRecommendation>>() {});

        assertThat(products).hasSize(2);
        assertThat(products.get(0).name()).isEqualTo("Mechanical Keyboard");
        assertThat(products.get(0).price()).isEqualTo(129.99);
        assertThat(products.get(1).name()).isEqualTo("Ergonomic Mouse");
    }

    @Test
    @DisplayName("Should return both ChatResponse metadata and Entity via responseEntity(Class<T>)")
    void testResponseEntity() {
        String jsonOutput = """
                {
                    "ticketId": "TCK-888",
                    "issueCategory": "BILLING",
                    "priority": "MEDIUM",
                    "summary": "Double charge on invoice",
                    "actionItems": ["Initiate partial refund"],
                    "assignedDepartment": "FINANCE"
                }
                """;

        ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                .model("gpt-4o")
                .usage(new DefaultUsage(50, 80, 130))
                .build();

        ChatResponse mockResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage(jsonOutput))),
                metadata
        );

        when(mockChatModel.call(any(Prompt.class))).thenReturn(mockResponse);

        ChatClient chatClient = ChatClient.builder(mockChatModel).build();

        org.springframework.ai.chat.client.ResponseEntity<ChatResponse, SupportTicketResolution> responseEntity =
                chatClient.prompt()
                        .user("Resolve ticket TCK-888")
                        .call()
                        .responseEntity(SupportTicketResolution.class);

        assertThat(responseEntity).isNotNull();
        // Check Metadata from response()
        assertThat(responseEntity.response().getMetadata().getModel()).isEqualTo("gpt-4o");
        assertThat(responseEntity.response().getMetadata().getUsage().getTotalTokens()).isEqualTo(130);

        // Check typed Entity from entity()
        SupportTicketResolution ticket = responseEntity.entity();
        assertThat(ticket.ticketId()).isEqualTo("TCK-888");
        assertThat(ticket.assignedDepartment()).isEqualTo("FINANCE");
    }
}
