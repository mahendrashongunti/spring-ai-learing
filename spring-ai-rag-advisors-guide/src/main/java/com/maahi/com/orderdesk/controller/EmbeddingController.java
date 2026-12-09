package com.maahi.com.orderdesk.controller;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/embedding")
public class EmbeddingController {
    private final EmbeddingModel embeddingModel;

    public EmbeddingController(EmbeddingModel embeddingModel) {
        this.embeddingModel = embeddingModel;
    }

    @GetMapping("/embed")
    public ResponseEntity<Map<String, String>> getVectorsForAText(@RequestParam String text) {
        float[] vector = embeddingModel.embed(text);
        return ResponseEntity.ok()
                .body(Map.of(
                        "vector-dimensions",
                        String.valueOf(vector.length),
                        "vector-first_five",
                        Arrays.toString(Arrays.copyOf(vector, 5))));
    }

    public record SentenceScore(String sentence, double score) {}

    static final List<String> POLICY_SENTENCES = List.of(
            "You can return most items within 10 days of delivery.",
            "Delivery is free for orders above INR 499.",
            "Electronics come with a 1-year manufacturer warranty.",
            "Cash on delivery is available for orders up to INR 5,000.");

    @GetMapping("/similar")
    public ResponseEntity<List<SentenceScore>> similar(@RequestParam("q") String question) {
        float[] questionVector = embeddingModel.embed(question);
        List<float[]> sentenceVectors = embeddingModel.embed(POLICY_SENTENCES);

        List<SentenceScore> sentenceScoreList = POLICY_SENTENCES.stream()
                .map(s -> new SentenceScore(
                        s, cosineSimilarity(questionVector, sentenceVectors.get(POLICY_SENTENCES.indexOf(s)))))
                .sorted(Comparator.comparingDouble(SentenceScore::score).reversed())
                .toList();
        return ResponseEntity.ok().body(sentenceScoreList);
    }

    static double cosineSimilarity(float[] a, float[] b) {
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return Math.round(dot / (Math.sqrt(normA) * Math.sqrt(normB)) * 1000) / 1000.0;
    }
}
