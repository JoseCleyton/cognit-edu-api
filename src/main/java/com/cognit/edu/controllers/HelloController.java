package com.cognit.edu.controllers;

import org.springframework.web.bind.annotation.RestController;

import lombok.extern.slf4j.Slf4j;

import org.springframework.web.bind.annotation.GetMapping;  
import org.springframework.http.ResponseEntity; 

@RestController
@Slf4j 
public class HelloController {

    @GetMapping("hello")
    public ResponseEntity<String> getMethodName() {
        log.info("Received request for /hello");
        return ResponseEntity.ok("Hello, Worlds!");
    }
    
}
