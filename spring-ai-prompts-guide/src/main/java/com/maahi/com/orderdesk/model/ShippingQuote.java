package com.maahi.com.orderdesk.model;

import java.math.BigDecimal;

public record ShippingQuote(String city, boolean isDeliverable, int days, int shippingCost) {}
