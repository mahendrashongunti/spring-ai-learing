package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.ai.etl.service.PolicyIngestionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/ingest")
public class IngestController {
    private final PolicyIngestionService policyIngestionService;

    public IngestController(PolicyIngestionService policyIngestionService) {
        this.policyIngestionService = policyIngestionService;
    }

    @PostMapping("/policy")
    public ResponseEntity<PolicyIngestionService.IngestResult> ingest() throws IOException {
        return ResponseEntity.ok().body(policyIngestionService.ingest());
    }
}
