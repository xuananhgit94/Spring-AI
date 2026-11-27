package com.example.learninghub.springai.model;

import java.util.List;

/**
 * Record representing a single product recommendation.
 * Used to demonstrate ChatClient mapping to generic collections:
 * .entity(new ParameterizedTypeReference<List<ProductRecommendation>>() {})
 */
public record ProductRecommendation(
        String productId,
        String name,
        String category,
        double price,
        List<String> keyFeatures,
        String recommendationReason
) {}
