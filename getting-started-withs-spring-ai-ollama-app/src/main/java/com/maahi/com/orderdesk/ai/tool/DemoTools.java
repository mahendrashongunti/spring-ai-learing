package com.maahi.com.orderdesk.ai.tool;

import org.springframework.ai.tool.annotation.Tool;

import java.math.BigDecimal;

public class DemoTools {

    @Tool(description = "is eligible for free shipping - if true then reliable or else false - on with in India , pass the total price here")
    boolean isFreeShipping(BigDecimal totalPrice){
        return totalPrice.intValue()>499;
    }
}

