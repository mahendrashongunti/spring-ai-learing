package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.ai.tool.OrderDetailsTools;
import lombok.AllArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@AllArgsConstructor
@RequestMapping("/api/v1/tools")
public class ToolChatController {
    private final ChatClient supportClient;
    private final OrderDetailsTools orderDetailsTools;

    @GetMapping("/ask")
    String ask(@RequestParam String question) {
        return supportClient
                .prompt()
                .user(question)
                .tools(orderDetailsTools)
                .call()
                .content();
    }
}
