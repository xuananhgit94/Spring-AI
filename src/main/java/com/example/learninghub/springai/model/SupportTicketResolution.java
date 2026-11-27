package com.example.learninghub.springai.model;

import java.util.List;

/**
 * Record representing structured output for ticket resolution.
 * Demonstrates mapping LLM responses directly to typed Java objects via ChatClient .entity(SupportTicketResolution.class).
 */
public record SupportTicketResolution(
        String ticketId,
        String issueCategory,
        String priority,
        String summary,
        List<String> actionItems,
        String assignedDepartment
) {}
