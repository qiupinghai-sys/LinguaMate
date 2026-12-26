package com.linguamate;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
class HealthController {
    @GetMapping("/api/v1/health")
    Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
