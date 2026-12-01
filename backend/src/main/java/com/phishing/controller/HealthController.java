package com.phishing.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 서버 상태 확인용. 외부 감시 서비스(UptimeRobot 등)가 주기적으로 호출해
 * Render 무료 서버가 잠들지 않게 한다. DB·외부 API를 건드리지 않는다.
 */
@RestController
@Tag(name = "상태 확인 API", description = "서버가 켜져 있는지 확인")
public class HealthController {

    @GetMapping("/api/v1/health")
    @Operation(summary = "서버 상태 확인", description = "서버가 켜져 있으면 200과 status UP을 돌려줍니다")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP"));
    }
}
