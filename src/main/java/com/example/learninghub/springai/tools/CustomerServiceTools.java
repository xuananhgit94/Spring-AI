package com.example.learninghub.springai.tools;

import com.example.learninghub.springai.model.OrderStatusResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Enterprise customer support tools demonstrating Spring AI Tool Calling.
 * These methods are registered to ChatClient via .tools(new CustomerServiceTools())
 * or via @Bean injection and auto-handled by ToolCallingAdvisor.
 */
@Component
public class CustomerServiceTools {

    private static final Logger log = LoggerFactory.getLogger(CustomerServiceTools.class);

    @Tool(description = "Check real-time shipping and fulfillment status for a customer order")
    public OrderStatusResponse checkOrderStatus(@ToolParam(description = "The unique order tracking ID, e.g. ORD-1001") String orderId) {
        log.info("Executing Tool: checkOrderStatus for orderId: {}", orderId);

        if ("ORD-1001".equalsIgnoreCase(orderId)) {
            return new OrderStatusResponse(orderId, "DELIVERED", "2026-09-08", "FedEx Express", 149.99);
        } else if ("ORD-2002".equalsIgnoreCase(orderId)) {
            return new OrderStatusResponse(orderId, "IN_TRANSIT", "2026-09-12", "DHL Global", 450.00);
        } else {
            return new OrderStatusResponse(orderId, "PROCESSING", "2026-09-15", "Standard Post", 79.50);
        }
    }

    @Tool(description = "Calculate dynamic discount for promotion coupon and customer order value")
    public String calculateDiscount(
            @ToolParam(description = "Coupon code, e.g. PROMO20, VIP50") String couponCode,
            @ToolParam(description = "Total purchase amount in USD") double totalAmount) {
        log.info("Executing Tool: calculateDiscount for coupon: {}, amount: {}", couponCode, totalAmount);

        if ("PROMO20".equalsIgnoreCase(couponCode)) {
            double discount = totalAmount * 0.20;
            return String.format("Coupon %s valid: 20%% off. Saved $%.2f. Final price: $%.2f", couponCode, discount, totalAmount - discount);
        } else if ("VIP50".equalsIgnoreCase(couponCode)) {
            double discount = totalAmount * 0.50;
            return String.format("VIP Coupon %s valid: 50%% off. Saved $%.2f. Final price: $%.2f", couponCode, discount, totalAmount - discount);
        }
        return String.format("Coupon %s is invalid or expired. No discount applied. Price remains $%.2f", couponCode, totalAmount);
    }

    @Tool(description = "Get store operating hours for customer service branches in specific cities")
    public String getStoreHours(@ToolParam(description = "City name, e.g. Hanoi, Tokyo, New York") String city) {
        log.info("Executing Tool: getStoreHours for city: {}", city);
        return switch (city.toLowerCase()) {
            case "hanoi" -> "Hanoi Flagship Branch: Mon-Sat 08:30 - 21:00, Sunday 09:00 - 18:00 (GMT+7)";
            case "tokyo" -> "Tokyo Ginza Store: Mon-Sun 10:00 - 20:00 (GMT+9)";
            case "new york" -> "NYC Fifth Avenue: Mon-Fri 09:00 - 19:00, Sat-Sun 10:00 - 18:00 (EST)";
            default -> "Standard branches in " + city + " are open Mon-Fri 09:00 - 17:00 local time.";
        };
    }
}
