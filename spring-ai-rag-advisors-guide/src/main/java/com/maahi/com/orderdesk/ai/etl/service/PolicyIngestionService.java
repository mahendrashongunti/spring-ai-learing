package com.maahi.com.orderdesk.ai.etl.service;

import com.maahi.com.orderdesk.ai.vectorstore.SimpleVectorStoreConfig;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class PolicyIngestionService {
    public static final String FILE_EXTENSION = ".md";
    private final VectorStore vectorStore;
    private final Logger log = LoggerFactory.getLogger(PolicyIngestionService.class);
    private static final String POLICY_FILE_PATH_PATTERN = "classpath:policies/*md";

    public PolicyIngestionService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public record IngestResult(int files, int sections, int chunks, long millis) {}

    public IngestResult ingest() throws IOException {
        long start = System.currentTimeMillis();

        Resource[] resourcesFiles = new PathMatchingResourcePatternResolver().getResources(POLICY_FILE_PATH_PATTERN);
        List<Document> documentList = createDocumentListForIngestion(resourcesFiles);

        List<Document> chunks = createChunks(documentList);

        deleteOldChuckForEachFile(resourcesFiles);

        saveChucksToSimpleVectorStore(chunks);

        long millis = System.currentTimeMillis() - start;
        IngestResult ingestResult = new IngestResult(resourcesFiles.length, documentList.size(), chunks.size(), millis);
        log.info("ingestResult = {} ", ingestResult);
        return ingestResult;
    }

    private void saveChucksToSimpleVectorStore(List<Document> chunks) {
        vectorStore.add(chunks);
        if (vectorStore instanceof SimpleVectorStore simple) {
            SimpleVectorStoreConfig.STORE_FILE.getParentFile().mkdirs();
            simple.save(SimpleVectorStoreConfig.STORE_FILE);
        }
    }

    private static @NonNull List<Document> createChunks(List<Document> documentList) {
        TokenTextSplitter splitter =
                TokenTextSplitter.builder().withChunkSize(300).build();
        return splitter.apply(documentList);
    }

    private void deleteOldChuckForEachFile(Resource[] resourcesFiles) {
        for (Resource resourceFile : resourcesFiles) {
            String topic = getTopic(resourceFile);
            vectorStore.delete("topic == '" + topic + "'");
        }
    }

    private static @NonNull String getTopic(Resource resourceFile) {
        return Objects.requireNonNull(resourceFile.getFilename()).replace(FILE_EXTENSION, "");
    }

    private static @NonNull List<Document> createDocumentListForIngestion(Resource[] resourcesFiles) {
        List<Document> documentList = new ArrayList<>();
        for (Resource resourceFile : resourcesFiles) {
            addToDocumentListUsingMarkdownReader(resourceFile, documentList);
        }
        documentList = documentList.stream()
                .map(d -> new Document(d.getMetadata().get("title") + "\n" + d.getText(), d.getMetadata()))
                .toList();
        return documentList;
    }

    private static void addToDocumentListUsingMarkdownReader(Resource resourceFile, List<Document> documentList) {
        if (resourceFile.exists()) {
            String topic = getTopic(resourceFile);
            MarkdownDocumentReaderConfig config = MarkdownDocumentReaderConfig.builder()
                    .withAdditionalMetadata("topic", topic)
                    .withAdditionalMetadata("source", resourceFile.getFilename())
                    .build();
            documentList.addAll(new MarkdownDocumentReader(resourceFile, config).get());
        }
    }
}
