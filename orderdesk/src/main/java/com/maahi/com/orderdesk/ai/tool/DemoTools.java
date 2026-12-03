package com.maahi.com.orderdesk.ai.tool;

import java.math.BigDecimal;
import org.springframework.ai.tool.annotation.Tool;

public class DemoTools {

    @Tool(
            description =
                    "is eligible for free shipping - if true then reliable or else false - on with in India , pass the total price here")
    boolean isFreeShipping(BigDecimal totalPrice) {
        return totalPrice.intValue() > 499;
    }
}
