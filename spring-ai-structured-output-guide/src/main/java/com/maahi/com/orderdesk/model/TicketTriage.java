package com.maahi.com.orderdesk.model;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

public record TicketTriage(
        @JsonPropertyDescription("Order id such as ORD-1042, or NONE if the message has none")
        String orderId,

        @JsonPropertyDescription("summarize the problem One sentence of at most 15 words")
        String Summary,

        Category category,
        Priority priority) {

    public enum Category {
        RETURN,
        DELIVERY,
        PAYMENT,
        WARRANTY,
        OTHER
    }

    public enum Priority {
        LOW,
        MEDIUM,
        HIGH
    }
}
