package com.maahi.com.orderdesk.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/sse")
public class StreamSSEController {
    private final ChatClient supportClient;
    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public StreamSSEController(@Qualifier("supportClient") ChatClient supportClient) {
        this.supportClient = supportClient;
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<String>> see(@RequestParam("q") String question) {
        Flux<String> response = supportClient.prompt().user(question).stream().content();
        return ResponseEntity.ok().body(response);
    }

    // Each piece wrapped in JSON, so the browser keeps its leading space easer to handle
    @GetMapping(path = "/strearm-json", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<Map<String, String>>> streamJson(@RequestParam("q") String question) {

        Flux<Map<String, String>> response = supportClient.prompt().user(question).stream()
                .content()
                .map(output -> Map.of("text", output))
                .doOnCancel(() -> log.info(" the task was canceled as the client disconnected"));
        return ResponseEntity.ok().body(response);
    }

    @PostMapping(path = "/stream-long-json", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<Flux<Map<String, String>>> streamLongJson(@RequestBody() String text) {
        return streamJson(text);
    }
}
