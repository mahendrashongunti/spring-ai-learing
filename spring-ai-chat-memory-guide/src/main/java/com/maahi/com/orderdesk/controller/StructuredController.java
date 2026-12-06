package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.model.OrderLine;
import com.maahi.com.orderdesk.model.TicketTriage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.StructuredOutputValidationAdvisor;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/struct")
public class StructuredController {
    private final ChatClient chatClient;
    private final Logger log = LoggerFactory.getLogger(StructuredController.class);

    public StructuredController(ChatClient.Builder builder) {
        //        this.chatClient = builder.defaultAdvisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
        //                .build();
        this.chatClient = builder.build();
    }

    private static final String TRIAGE = """
        You sort customer messages for the OrderDesk support team.
        Category: RETURN, DELIVERY, PAYMENT, WARRANTY or OTHER.
        Order id: copy it exactly if the message has one, such as ORD-1042, else write NONE.
        Priority HIGH: money lost, damaged or missing items. LOW: questions only.\
        summary must be one sentence with at most 12 words summary the problem
        """;

    @GetMapping("/format")
    public ResponseEntity<String> format() {
        String structFormatInstruction = new BeanOutputConverter<>(TicketTriage.class).getFormat();
        log.info("structFormatInstruction  = {}", structFormatInstruction);
        return ResponseEntity.ok().body(structFormatInstruction);
    }

    @GetMapping("/triage")
    public ResponseEntity<TicketTriage> triage(@RequestParam("q") String complaint) {
        TicketTriage response =
                chatClient.prompt().system(TRIAGE).user(complaint).call().entity(TicketTriage.class);
        return ResponseEntity.ok().body(response);
    }

    @GetMapping("/lines")
    public ResponseEntity<List<OrderLine>> lines(@RequestParam("msg") String message) {
        List<OrderLine> orderLineList = chatClient
                .prompt()
                .system("List every product and its quantity ")
                .user(message)
                .call()
                .entity(new ParameterizedTypeReference<List<OrderLine>>() {});

        return ResponseEntity.ok().body(orderLineList);
    }

    @GetMapping("/details")
    public ResponseEntity<Map<String, Object>> details(@RequestParam("msg") String message) {
        Map<String, Object> response = chatClient
                .prompt()
                .system("Extract every detail of this delivery address as key-value pairs")
                .user(message)
                .call()
                .entity(new ParameterizedTypeReference<Map<String, Object>>() {});
        return ResponseEntity.ok().body(response);
    }

    @GetMapping("/triage-native")
    public ResponseEntity<TicketTriage> triageNative(@RequestParam("q") String complaint) {
        TicketTriage ticketTriage = chatClient
                .prompt()
                .system(TRIAGE)
                .user(complaint)
                .call()
                .entity(TicketTriage.class, ChatClient.EntityParamSpec::useProviderStructuredOutput);
        return ResponseEntity.ok().body(ticketTriage);
    }

    @GetMapping("/triage-validate")
    public ResponseEntity<TicketTriage> triageValidate(@RequestParam("q") String complaint) {
        TicketTriage ticketTriage = chatClient
                .prompt()
                .system(TRIAGE)
                .user(complaint)
                .advisors(StructuredOutputValidationAdvisor.builder()
                        .outputType(TicketTriage.class)
                        .maxRepeatAttempts(2)
                        .build())
                .call()
                .entity(TicketTriage.class, ChatClient.EntityParamSpec::useProviderStructuredOutput);

        return ResponseEntity.ok().body(ticketTriage);
    }
}
