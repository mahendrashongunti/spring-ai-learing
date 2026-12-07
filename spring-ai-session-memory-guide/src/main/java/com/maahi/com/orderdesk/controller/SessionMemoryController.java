package com.maahi.com.orderdesk.controller;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/session")
public class SessionMemoryController {
    private final ChatClient supportClient;
    private final SessionService sessionService;
    private final SessionMemoryAdvisor sessionMemoryAdvisor;

    public SessionMemoryController(
            @Qualifier("supportClient") ChatClient supportClient, SessionService sessionService) {
        this.supportClient = supportClient;
        this.sessionService = sessionService;
        this.sessionMemoryAdvisor = SessionMemoryAdvisor.builder(sessionService).build();
    }

    // Stateless baseline: does not attach sessionMemoryAdvisor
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

    // Stateful chat backed by SessionService + SessionMemoryAdvisor
    @PostMapping("/chat/{customer_id}")
    public ResponseEntity<String> chatWithSession(
            @PathVariable("customer_id") String customer_id, @RequestBody String question) {
        String response = supportClient
                .prompt()
                .user(spec -> spec.text("Question : {question} , customer_id : {customer_id}")
                        .param("question", question)
                        .param("customer_id", customer_id))
                .advisors(advisorSpec ->
                        advisorSpec.advisors(sessionMemoryAdvisor).param(MemoryAdvisor.CONVERSATION_ID, customer_id))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    @GetMapping("/chat/history/{customer_id}")
    public ResponseEntity<List<String>> getChatHistory(@PathVariable("customer_id") String customer_id) {
        List<String> listOfConversations = sessionService.getActiveMessages(customer_id).stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList();
        return ResponseEntity.ok().body(listOfConversations);
    }

    @DeleteMapping("/chat/{customer_id}")
    public ResponseEntity<Void> clearSession(@PathVariable("customer_id") String customer_id) {
        sessionService.delete(customer_id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/ask-with-usage")
    Map<String, Object> askWithUsage(@RequestParam String question) {
        ChatResponse response = supportClient.prompt().user(question).call().chatResponse();
        Usage usage = Objects.requireNonNull(response).getMetadata().getUsage();
        return Map.of(
                "answer",
                        Objects.requireNonNull(Objects.requireNonNull(response.getResult())
                                .getOutput()
                                .getText()),
                "promptTokens", usage.getPromptTokens(),
                "completionTokens", usage.getCompletionTokens());
    }
}
