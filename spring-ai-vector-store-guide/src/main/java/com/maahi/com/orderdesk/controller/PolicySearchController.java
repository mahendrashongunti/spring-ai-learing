package com.maahi.com.orderdesk.controller;

import org.jspecify.annotations.NonNull;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/policy")
public class PolicySearchController {
    private final VectorStore vectorStore;

    public PolicySearchController(@Qualifier("simpleVStore") VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @GetMapping("/search")
    ResponseEntity<List<SearchHit>> search(
            @RequestParam("q") String question,
            @RequestParam(value = "top", defaultValue = "4") int topK,
            @RequestParam(defaultValue = "0.0") double threshold,
            @RequestParam(required = false) String topic) {
        List<SearchHit> searchHits = getSearchHitsServiceMethod(question, topK, threshold, topic);
        return ResponseEntity.ok().body(searchHits);
    }

    private @NonNull List<SearchHit> getSearchHitsServiceMethod(
            String question, int topK, double threshold, String topic) {
        SearchRequest searchRequest = buildSearchRequest(question, topK, threshold, topic);
        List<Document> documents = vectorStore.similaritySearch(searchRequest);
        return documents.stream()
                .map(document -> new SearchHit(
                        Objects.isNull(document.getScore()) ? null : Math.round(document.getScore() * 1000) / 1000.0,
                        String.valueOf(document.getMetadata().get("topic")),
                        document.getText()))
                .toList();
    }

    private static @NonNull SearchRequest buildSearchRequest(
            String question, int topK, double threshold, String topic) {
        Filter.Expression expression = Objects.isNull(topic)
                ? null
                : new FilterExpressionBuilder().eq("topic", topic).build();
        return SearchRequest.builder()
                .query(question)
                .topK(topK)
                .similarityThreshold(threshold)
                .filterExpression(expression)
                .build();
    }

    record SearchHit(Double score, String topic, String text) {}
}
