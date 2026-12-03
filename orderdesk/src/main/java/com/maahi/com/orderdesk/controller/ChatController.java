package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.ai.tool.DemoTools;
import com.maahi.com.orderdesk.model.DemoObject;
import com.maahi.com.orderdesk.model.ShippingQuote;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping(path = "/api/v1/chats")
public class ChatController {

    private final ChatClient supportClient;
    private final ChatClient summaryClient;

    public ChatController(
            @Qualifier("supportClient") ChatClient supportClient,
            @Qualifier("summaryClient") ChatClient summaryClient) {
        this.supportClient = supportClient;
        this.summaryClient = summaryClient;
    }

    @GetMapping("/")
    public ResponseEntity<DemoObject> TestingApi() {
        return new ResponseEntity<>(DemoObject.value(), HttpStatus.OK);
    }

    // 1. The simplest call: a question in, a String out
    @GetMapping("/ask")
    public ResponseEntity<String> ask(@RequestParam("q") String question) {

        String response = supportClient
                .prompt()
                .user(question)
                .tools(new DemoTools())
                .call()
                .content();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    // 2. A user message built from a template and a parameter
    @GetMapping("/greet")
    public ResponseEntity<String> greet(@RequestParam("customer") String customer) {
        String response = supportClient
                .prompt()
                .user(u ->
                        u.text("Greet {name} and ask how can help u today . ").param("name", customer))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    // 3. A Java record instead of a String

    @GetMapping("/quote")
    public ResponseEntity<ShippingQuote> quote(
            @RequestParam("city") String city, @RequestParam("order-value") BigDecimal orderValue) {
        ShippingQuote quote = supportClient
                .prompt()
                .user(u -> u.text("Give the delivery quote for an order of INR{orderValue} to location {city} . ")
                        .param("orderValue", orderValue)
                        .param("city", city))
                .call()
                .entity(ShippingQuote.class);
        return ResponseEntity.ok().body(quote);
    }

    @GetMapping("/ask-with-usage")
    public Map<String, @Nullable String> askWithUsage(@RequestParam("q") String question) {
        ChatResponse chatResponse = supportClient.prompt().user(question).call().chatResponse();
        Usage usage = Objects.requireNonNull(chatResponse).getMetadata().getUsage();
        return Map.of(
                "answer",
                Objects.requireNonNull(Objects.requireNonNull(chatResponse.getResult())
                        .getOutput()
                        .getText()),
                "promptTokens",
                usage.getPromptTokens().toString(),
                "completionTokens",
                usage.getCompletionTokens().toString());
    }

    // 5. Options for one request only
    @GetMapping("/ask-creative")
    public ResponseEntity<String> askCreative(@RequestParam("q") String question) {
        String response = supportClient
                .prompt()
                .user(question)
                .options(OllamaChatOptions.builder().temperature(0.9))
                .call()
                .content();
        return ResponseEntity.ok().body(response);
    }

    // 6. A second ChatClient with its own system prompt
    @GetMapping("/summary")
    public ResponseEntity<String> summary(@RequestParam("message") String message) {
        String response = summaryClient.prompt().user(message).call().content();
        return ResponseEntity.ok().body(response);
    }

    // For EventSource in the browser, which can only send GET requests
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<String>> stream(@RequestParam("q") String question) {
        Flux<String> response = supportClient.prompt().user(question).stream().content();
        return ResponseEntity.ok().body(response);
    }
}
