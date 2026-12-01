package com.maahi.com.orderdesk.controller;

import com.maahi.com.orderdesk.ai.tool.DemoTools;
import com.maahi.com.orderdesk.model.DemoObject;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController()
@RequestMapping(path = "/api/v1")
public class ChatController {

    @Autowired
    private ChatClient supportClient;

    @GetMapping("/")
    public ResponseEntity<DemoObject> TestingApi() {
        return new ResponseEntity<>(DemoObject.value(), HttpStatus.OK);
    }

    @GetMapping("/ask")
    public ResponseEntity<String> ask(@RequestParam("q") String userInput) {

        String response =  supportClient
                .prompt()
                .user(userInput)
                .tools(new DemoTools())
                .call()
                .content();
        return new ResponseEntity<>(response, HttpStatus.OK);
    }


}
