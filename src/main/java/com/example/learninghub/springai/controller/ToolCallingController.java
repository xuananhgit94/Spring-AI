package com.example.learninghub.springai.controller;

import com.example.learninghub.springai.tools.CustomerServiceTools;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controller 5: Function / Tool Calling with ToolCallingAdvisor
 * Demonstrates:
 * 1. Automatic Tool Resolution: ChatClient auto-registers ToolCallingAdvisor to execute @Tool methods
 * 2. Pre-configured ChatClient with default tools (@Qualifier("customerSupportChatClient"))
 * 3. Disabling ToolCallingAdvisor per-call via AdvisorParams.toolCallingAdvisorAutoRegister(false)
 * 4. Observing tool calling loops & results
 */
@RestController
@RequestMapping("/tools")
public class ToolCallingController {

    private final ChatClient defaultChatClient;
    private final ChatClient customerSupportChatClient;
    private final CustomerServiceTools customerServiceTools;

    public ToolCallingController(
            ChatClient defaultChatClient,
            @Qualifier("customerSupportChatClient") ChatClient customerSupportChatClient,
            CustomerServiceTools customerServiceTools) {
        this.defaultChatClient = defaultChatClient;
        this.customerSupportChatClient = customerSupportChatClient;
        this.customerServiceTools = customerServiceTools;
    }

    /**
     * 1. Automatic Tool Execution via Auto-Registered ToolCallingAdvisor
     * The model analyzes the user question, detects that it needs order information,
     * calls CustomerServiceTools.checkOrderStatus(orderId), and formulates the response.
     * Endpoint: GET /api/spring-ai/tools/order-status?orderId=ORD-1001
     */
    @GetMapping("/order-status")
    public Map<String, String> checkOrderStatus(
            @RequestParam(defaultValue = "ORD-1001") String orderId,
            @RequestParam(required = false) String inquiry) {

        if (inquiry == null || inquiry.isBlank()) {
            inquiry = "What is the delivery status for order " + orderId + "?";
        }

        String response = this.defaultChatClient.prompt()
                .tools(this.customerServiceTools)
                .user(inquiry)
                .call()
                .content();

        return Map.of(
                "orderId", orderId,
                "inquiry", inquiry,
                "resolution", response
        );
    }

    /**
     * 2. Multiple Tool Calls in a single conversation: Discount calculation + Store Hours
     * Endpoint: GET /api/spring-ai/tools/multi-tools?coupon=PROMO20&amount=250&city=Hanoi
     */
    @GetMapping("/multi-tools")
    public Map<String, String> multiTools(
            @RequestParam(defaultValue = "PROMO20") String coupon,
            @RequestParam(defaultValue = "250.0") double amount,
            @RequestParam(defaultValue = "Hanoi") String city) {

        String prompt = String.format(
                "Please calculate my discount for coupon '%s' on a $%s order, and also tell me the store hours for %s branch.",
                coupon, amount, city
        );

        String response = this.defaultChatClient.prompt()
                .tools(this.customerServiceTools)
                .user(prompt)
                .call()
                .content();

        return Map.of("prompt", prompt, "answer", response);
    }

    /**
     * 3. Disabling ToolCallingAdvisor Auto-Registration per call
     * As documented in the Spring AI manual:
     * When auto-registration is disabled, tool schemas are sent to the model,
     * but the model's tool calls are NOT executed automatically by the advisor.
     * Endpoint: GET /api/spring-ai/tools/disable-auto?orderId=ORD-2002
     */
    @GetMapping("/disable-auto")
    public Map<String, Object> disableAutoToolExecution(@RequestParam(defaultValue = "ORD-2002") String orderId) {
        String prompt = "Please check tracking info for order " + orderId;

        ChatResponse response = this.defaultChatClient.prompt()
                .tools(this.customerServiceTools)
                .advisors(AdvisorParams.toolCallingAdvisorAutoRegister(false))
                .user(prompt)
                .call()
                .chatResponse();

        boolean hasToolCalls = response.getResult() != null
                && response.getResult().getOutput() != null
                && response.getResult().getOutput().hasToolCalls();

        return Map.of(
                "prompt", prompt,
                "autoExecutionDisabled", true,
                "modelReturnedToolCallsDirectly", hasToolCalls,
                "rawContent", response.getResult().getOutput().getText() != null ? response.getResult().getOutput().getText() : "(Tool execution was intercepted)"
        );
    }

    /**
     * 4. Using Pre-configured CustomerSupportChatClient (Tools & Memory pre-wired at bean level)
     * Endpoint: GET /api/spring-ai/tools/support-desk?conversationId=sup-999&message=When does the Tokyo branch close?
     */
    @GetMapping("/support-desk")
    public Map<String, String> supportDesk(
            @RequestParam(defaultValue = "sup-999") String conversationId,
            @RequestParam(defaultValue = "When does the Tokyo store close and what is order ORD-1001 status?") String message) {

        String response = this.customerSupportChatClient.prompt()
                .advisors(SessionAdvisors.session(conversationId))
                .user(message)
                .call()
                .content();

        return Map.of(
                "conversationId", conversationId,
                "message", message,
                "supportResponse", response
        );
    }
}
