package com.phishing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.beans.factory.annotation.Value;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OpenAiService {

    @Value("${openai.api.key}")
    private String OPENAI_API_KEY;

    // OpenAI는 유료라 하루 호출 상한을 둔다 (URL·이미지·음성·챗봇 합계, Render 환경변수 OPENAI_DAILY_LIMIT로 변경)
    @Value("${openai.daily-limit}")
    private int dailyLimit;

    private final ApiUsageLimiter apiUsageLimiter;
    private static final String API_URL = "https://api.openai.com/v1/chat/completions";
    private final RestTemplate restTemplate = new RestTemplate();

    // 세 분석(URL·이미지·음성)이 같이 쓰는 답변 형식.
    // 예전에는 "반드시 아래 항목을 분석하세요"라고 시켜서 관련 없는 항목까지 매번 "~ 여부: 없음"으로 나열하는 고정 멘트가 나왔다.
    // 기준은 판단에만 쓰고, 실제로 해당하는 근거만 원문 인용과 함께 쓰게 한다.
    // "위험도:"·"피싱 종류:"·"할 일:" 줄은 AiResultParser가 읽으므로 이름을 바꾸면 안 된다.
    private static final String ANSWER_FORMAT = """

            【답변 형식】 아래 형식을 그대로 지키고, 다른 머리말·맺음말은 쓰지 마세요.
            위험도: (SAFE / LOW / MEDIUM / HIGH / CRITICAL 중 하나)
            요약: (무엇이고 왜 그렇게 판단했는지 한 문장)
            근거:
            - (실제로 찾은 근거. 해당 부분을 "따옴표"로 짧게 인용)
            할 일: (사용자가 지금 해야 할 행동 한 문장)
            피싱 종류: (%s 중 하나)

            【작성 규칙】
            - 근거는 1~3개. 판단 기준을 목록처럼 나열하지 말고, 해당하지 않는 기준은 언급하지 마세요.
            - 위험 요소가 없으면(SAFE) 근거는 1개만 쓰고 짧게 끝내세요.
            - "항상 조심하세요" 같은 일반적인 주의 문구는 쓰지 마세요.
            """;

    // URL 피싱 분석
    public String analyzeUrl(String url) {
        String system = """
                당신은 사이버 보안 전문가입니다. 주어진 URL이 피싱·악성 사이트인지 판단합니다.

                【판단 원칙】
                - google.com, naver.com, kakao.com, youtube.com, apple.com, microsoft.com, samsung.com, gov.kr 등
                  전 세계적으로 공인된 도메인은 SAFE로 판정하세요.
                - HTTPS 사용 여부는 사용자 메시지의 [참고]를 그대로 따르고, 스스로 판단하지 마세요.
                  HTTPS를 사용 중이면 "HTTPS 미사용"이라고 절대 쓰지 마세요.

                【판단 기준】 (해당하는 것만 근거로 쓰세요)
                - 유명 브랜드·기관을 흉내 낸 오타 도메인 (예: naver-login.co, kakao-pay.top)
                - 과도한 서브도메인, 특수문자, 무작위 문자열
                - login, verify, secure, account, update 같은 유도 키워드
                - 단축 URL, IP 주소 직접 접근
                """ + ANSWER_FORMAT.formatted("스미싱 / 파밍 / 피싱 / 정상");
        boolean isHttps = url.startsWith("https://");
        String user = "분석할 URL: " + url + "\n[참고] 이 URL은 " + (isHttps ? "HTTPS를 사용 중입니다. HTTPS 미사용 관련 언급을 하지 마세요." : "HTTPS를 사용하지 않습니다.");
        return call(system, user);
    }

    // 이미지(스미싱 문자) 분석
    public String analyzeImage(String extractedText) {
        String system = """
                당신은 스미싱·피싱 문자 탐지 전문가입니다. 휴대폰 화면 캡처에서 글자 인식(OCR)으로 뽑은 텍스트를 판단합니다.
                텍스트에 시계, 배터리, 메뉴 버튼 같은 화면 잡음이 섞여 있을 수 있으니 무시하세요.

                【판단 기준】 (해당하는 것만 근거로 쓰세요)
                - 은행·검찰·국세청·택배사 등 기관 사칭
                - 계좌 정지, 즉시, 오늘까지 같은 긴급·공포 조장
                - 링크 클릭이나 앱 설치 유도
                - 개인정보·인증번호·금전 요구
                - 어색한 문법, 개인 번호로 온 공식 안내
                """ + ANSWER_FORMAT.formatted("스미싱 / 파밍 / 피싱 / 보이스피싱 / 정상");
        String user = "분석할 문자 내용:\n" + extractedText;
        return call(system, user);
    }

    // 음성(보이스피싱) 분석
    public String analyzeVoice(String transcript) {
        String system = """
                당신은 보이스피싱 탐지 전문가입니다. 통화 녹음을 음성 인식으로 바꾼 텍스트를 판단합니다.
                음성 인식 결과라 문장부호가 없고 일부 단어가 잘못 인식되어 있을 수 있습니다. 문맥으로 이해하세요.

                【판단 기준】 (해당하는 것만 근거로 쓰세요)
                - 검찰·경찰·금감원·은행 등 기관 사칭
                - 계좌이체·현금 전달·상품권 구매 요구
                - 주민번호·계좌번호·비밀번호·인증번호 요구
                - 수사, 체포, 명의도용 같은 압박·협박
                - 특정 앱 설치나 원격 제어 유도
                """ + ANSWER_FORMAT.formatted("보이스피싱 / 피싱 / 정상");
        String user = "분석할 통화 내용:\n" + transcript;
        return call(system, user);
    }

    // 채팅 상담 (기존 호환용)
    public String analyzePhishing(String input) {
        String system = """
                당신은 피싱·사기 피해 예방 상담 전문가입니다.
                사용자의 질문이나 의심 내용에 대해 친절하고 명확하게 답변하세요.
                위험 여부와 대처 방법을 구체적으로 안내해 주세요.
                """;
        return call(system, input);
    }

    private String call(String systemPrompt, String userPrompt) {
        // 상한을 넘으면 OpenAI를 부르지 않고 예외 (try 밖에서 검사해 오류 문구로 삼켜지지 않게)
        apiUsageLimiter.acquire("OPENAI", dailyLimit);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(OPENAI_API_KEY);

            Map<String, Object> body = new HashMap<>();
            body.put("model", "gpt-4o-mini");

            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of("role", "system", "content", systemPrompt));
            messages.add(Map.of("role", "user", "content", userPrompt));

            body.put("messages", messages);
            body.put("temperature", 0.2);
            body.put("max_tokens", 500);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            ResponseEntity<Map> response = restTemplate.postForEntity(API_URL, request, Map.class);

            List<Map<String, Object>> choices = (List<Map<String, Object>>) response.getBody().get("choices");
            Map<String, Object> message = (Map<String, Object>) choices.get(0).get("message");
            return (String) message.get("content");

        } catch (Exception e) {
            // 실패 문구를 결과처럼 돌려주면 위험도 MEDIUM으로 이력에 저장되므로 예외로 올림 → 503 안내
            throw new ExternalApiException("AI 분석 서비스에 잠시 문제가 있어요. 잠시 후 다시 시도해 주세요.", e);
        }
    }
}