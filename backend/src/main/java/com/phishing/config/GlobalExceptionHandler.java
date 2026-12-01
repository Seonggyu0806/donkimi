package com.phishing.config;

import com.phishing.service.ApiUsageLimiter;
import com.phishing.service.ExternalApiException;
import com.phishing.service.LoginAttemptService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.HashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    // 잘못된 요청 (이미 신고한 번호, 이미 가입된 이메일, 비밀번호 불일치 등)
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", e.getMessage());
        response.put("data", null);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    // 입력값 검사(@Valid) 실패 → 첫 번째 위반 메시지를 그대로 안내 (예: "비밀번호는 8자 이상 64자 이하여야 합니다.")
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(err -> err.getDefaultMessage())
                .orElse("입력값을 확인해 주세요.");
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", message);
        response.put("data", null);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    // 요청 본문이 비었거나 JSON 형식이 아닌 경우 (500 대신 400)
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadable(HttpMessageNotReadableException e) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "요청 형식이 올바르지 않습니다.");
        response.put("data", null);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    // 유료 외부 API 하루 상한 초과 → 429 (앱은 오류 응답의 message를 알림창으로 보여줌)
    @ExceptionHandler(ApiUsageLimiter.DailyLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handleDailyLimit(ApiUsageLimiter.DailyLimitExceededException e) {
        return error(HttpStatus.TOO_MANY_REQUESTS,
                "오늘 " + e.featureName() + " 한도를 다 썼어요. 내일 다시 시도해 주세요.");
    }

    // 외부 API(OCR·STT·OpenAI) 실패 → 503 (실패 문구가 분석 결과로 저장되지 않게 예외로 올라옴)
    @ExceptionHandler(ExternalApiException.class)
    public ResponseEntity<Map<String, Object>> handleExternalApi(ExternalApiException e) {
        if (e.getCause() != null) e.getCause().printStackTrace();
        return error(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    // 로그인 시도 횟수 초과로 잠김 → 429
    @ExceptionHandler(LoginAttemptService.TooManyAttemptsException.class)
    public ResponseEntity<Map<String, Object>> handleTooManyLogin(LoginAttemptService.TooManyAttemptsException e) {
        return error(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
    }

    // 없는 주소 → 404 (예전에는 아래 공통 처리로 빠져 500이 나갔음)
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(NoResourceFoundException e) {
        return error(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다.");
    }

    // 주소는 있지만 방식이 다름 (예: POST 전용 주소에 GET) → 405
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return error(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다.");
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", message);
        response.put("data", null);
        return ResponseEntity.status(status).body(response);
    }

    // 그 외 예상치 못한 서버 오류
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleException(Exception e) {
        e.printStackTrace();
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.");
        response.put("data", null);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
