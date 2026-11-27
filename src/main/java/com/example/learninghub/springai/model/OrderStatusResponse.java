package com.example.learninghub.springai.model;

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
