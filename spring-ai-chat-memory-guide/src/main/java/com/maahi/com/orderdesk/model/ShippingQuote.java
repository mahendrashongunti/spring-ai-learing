package com.maahi.com.orderdesk.model;

public record ShippingQuote(String city, boolean isDeliverable, int days, int shippingCost) {}
