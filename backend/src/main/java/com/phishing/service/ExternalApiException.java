package com.phishing.service;

/**
 * 외부 API(Google Vision, 네이버 STT, OpenAI) 호출이 실패했을 때 던진다.
 * 예전에는 실패 문구를 정상 결과처럼 돌려줘서 그 문구가 AI 분석·이력 저장까지 흘러갔다.
 * GlobalExceptionHandler가 503과 사용자 안내 문구로 바꿔 응답한다.
 */
public class ExternalApiException extends RuntimeException {

    public ExternalApiException(String userMessage, Throwable cause) {
        super(userMessage, cause);
    }
}
