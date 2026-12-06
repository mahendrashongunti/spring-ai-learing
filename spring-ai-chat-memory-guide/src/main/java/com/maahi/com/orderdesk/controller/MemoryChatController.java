package com.maahi.com.orderdesk.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/memory")
@SuppressWarnings("deprecation")
public class MemoryChatController {
    private final ChatClient supportClient;
    private final ChatMemory chatMemory;
    private final MessageChatMemoryAdvisor chatMemoryAdvisor;

    public MemoryChatController(@Qualifier("supportClient") ChatClient supportClient, ChatMemory chatMemory) {
        this.supportClient = supportClient;
        this.chatMemory = chatMemory;
        this.chatMemoryAdvisor = MessageChatMemoryAdvisor.builder(chatMemory).build();
    }

    // this does not remember the conversation with the customer_id
    @GetMapping("/chat/{customer_id}")
    public ResponseEntity<String> chatNoMemory(
            @PathVariable("customer_id") String customer_id, @RequestParam("q") String question) {
        String response = supportClient
                .prompt()
                .user(spec -> spec.text("Question : {question} , customer_id : {customer_id}")
                        .param("question", question)
                        .param("customer_id", customer_id))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    // using chat with in memory

    @PostMapping("/chat/{customer_id}")
    public ResponseEntity<String> chatWithInMemory(
            @PathVariable("customer_id") String customer_id, @RequestBody() String question) {
        String response = supportClient
                .prompt()
                .user(spec -> spec.text("Question : {question} , customer_id : {customer_id}")
                        .param("question", question)
                        .param("customer_id", customer_id))
                .advisors(advisorSpec ->
                        advisorSpec.advisors(chatMemoryAdvisor).param(ChatMemory.CONVERSATION_ID, customer_id))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    @GetMapping("/chat/history/{customer_id}")
    public ResponseEntity<List<String>> getChatHistory(@PathVariable("customer_id") String customer_id) {
        List<String> listOfConversations = chatMemory.get(customer_id).stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList();
        return ResponseEntity.ok().body(listOfConversations);
    }

    @GetMapping("/ask-with-usage")
    Map<String, Object> askWithUsage(@RequestParam String question) {
        ChatResponse response = supportClient.prompt().user(question).call().chatResponse();
        Usage usage = response.getMetadata().getUsage();
        return Map.of(
                "answer", response.getResult().getOutput().getText(),
                "promptTokens", usage.getPromptTokens(),
                "completionTokens", usage.getCompletionTokens());
    }
}
