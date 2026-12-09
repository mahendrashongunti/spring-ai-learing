package com.maahi.com.orderdesk.controller;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.messages.AbstractMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/rag-advisors")
public class RagController {
    private final ChatClient supportClient;
    private final QuestionAnswerAdvisor questionAnswerAdvisor;
    private final RetrievalAugmentationAdvisor retrievalAugmentationAdvisor;

    public RagController(
            @Qualifier("supportClient") ChatClient supportClient,
            QuestionAnswerAdvisor questionAnswerAdvisor,
            RetrievalAugmentationAdvisor retrievalAugmentationAdvisor) {
        this.supportClient = supportClient;

        this.questionAnswerAdvisor = questionAnswerAdvisor;
        this.retrievalAugmentationAdvisor = retrievalAugmentationAdvisor;
    }

    @GetMapping("/rag/qa")
    public ResponseEntity<RagAnswer> askWithQuestionAndAnswer(@RequestParam String question) {
        ChatClientResponse chatClientResponse = supportClient
                .prompt()
                .advisors(questionAnswerAdvisor)
                .user(question)
                .call()
                .chatClientResponse();
        List<Document> documentList = extractDocuments(chatClientResponse, QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        return ResponseEntity.ok().body(RagAnswer.of(chatClientResponse, documentList));
    }

    @GetMapping("/rag/ra")
    public ResponseEntity<RagAnswer> askWithRag(@RequestParam String question) {
        ChatClientResponse chatClientResponse = supportClient
                .prompt()
                .advisors(retrievalAugmentationAdvisor)
                .user(question)
                .call()
                .chatClientResponse();
        List<Document> documentList =
                extractDocuments(chatClientResponse, RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        return ResponseEntity.ok().body(RagAnswer.of(chatClientResponse, documentList));
    }

    public record RagAnswer(String answer, List<String> sources) {

        public static RagAnswer of(ChatClientResponse chatClientResponse, List<Document> documentList) {
            String answer = getAnswer(chatClientResponse);
            List<String> sources = getStringList(documentList);
            return new RagAnswer(answer, sources);
        }

        private static @NonNull List<String> getStringList(List<Document> documentList) {
            return Objects.isNull(documentList)
                    ? List.of()
                    : documentList.stream()
                            .map(d -> d.getMetadata().get("source") + ": " + d.getText())
                            .toList();
        }

        private static @Nullable String getAnswer(ChatClientResponse chatClientResponse) {
            return Optional.ofNullable(chatClientResponse)
                    .map(ChatClientResponse::chatResponse)
                    .map(ChatResponse::getResult)
                    .map(Generation::getOutput)
                    .map(AbstractMessage::getText)
                    .orElse(null);
        }
    }

    private static List<Document> extractDocuments(ChatClientResponse response, String contextKey) {
        if (Optional.ofNullable(response)
                        .map(ChatClientResponse::context)
                        .orElseGet(Map::of)
                        .get(contextKey)
                instanceof List<?> rawList)
            return rawList.stream()
                    .filter(Document.class::isInstance)
                    .map(Document.class::cast)
                    .toList();
        return List.of();
    }
}
