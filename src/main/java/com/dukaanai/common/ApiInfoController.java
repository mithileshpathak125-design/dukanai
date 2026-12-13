package com.dukaanai.common;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ApiInfoController {

    @GetMapping
    public Map<String, String> index() {
        return Map.of(
                "application", "DukaanAI",
                "status", "running",
                "apiVersion", "v1",
                "health", "/actuator/health");
    }
}
