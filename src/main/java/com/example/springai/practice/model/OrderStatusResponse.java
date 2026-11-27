package com.example.springai.practice.model;

/**
 * Record representing order status details returned by CustomerServiceTools.
 */
public record OrderStatusResponse(
        String orderId,
        String status,
        String estimatedDeliveryDate,
        String carrier,
        double totalAmount
) {}
