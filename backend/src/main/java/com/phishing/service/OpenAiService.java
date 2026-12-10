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
            할 일: (사용자가 지금 해야 할 행동. 한 줄로, 여러 단계면 → 로 이어서)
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

    // 피해 대응 순서 (이미지·음성 분석과 챗봇 공통).
    // 예전에는 네 단계를 예시 한 줄로 줘서, 신분증 얘기가 없는 통화에도 "신분증 분실신고"를 권하고
    // 챗봇은 원격 연결 정황이 있어도 앱 삭제를 먼저 말하지 않았다 → 조건별 단계로 나누고 해당하는 것만 쓰게 한다.
    private static final String DAMAGE_STEPS = """
            피해 대응은 실제로 일어난 일에 해당하는 단계만, 아래 순서대로 쓰세요. 일어나지 않은 일의 단계는 빼세요.
              1. 원격제어·출처를 모르는 앱을 설치했거나 원격 연결을 수락했으면 → 가장 먼저 그 앱 삭제, 휴대폰 끄기(또는 데이터·와이파이 끄기)
              2. 송금했거나 계좌·카드 정보·인증번호를 넘겼으면 → 은행·카드사에 지급정지 요청
              3. 신분증 사진을 보냈으면 → 신분증 분실신고
              4. 마지막으로 112 신고
            """;

    // 이미 속은 정황이 보일 때의 규칙 (이미지·음성 공통).
    // 실제 카톡 캡처 시험에서 엄마가 이미 신분증·카드 사진을 보내고 원격 연결까지 수락했는데
    // "응답하지 말고 삭제하세요"라고 안내한 문제가 있어 추가
    private static final String ALREADY_VICTIM_RULE = """

            【이미 피해가 진행 중인 경우】
            대화에서 사용자가 이미 요구에 응한 정황(신분증·카드 사진 전송, 앱 설치·원격 연결, 링크 접속, 송금, 인증번호 전달)이 보이면
            - 위험도는 CRITICAL로 하세요.
            - 할 일은 "응답하지 마세요" 대신 지금 바로 할 피해 대응을 쓰세요.
            """ + DAMAGE_STEPS + """
            - 근거에 사용자가 응한 부분도 인용하세요.
            """;

    // 이미지(스미싱 문자) 분석
    public String analyzeImage(String extractedText) {
        String system = """
                당신은 스미싱·피싱 문자 탐지 전문가입니다. 휴대폰 화면 캡처(문자, 카카오톡 등)에서 글자 인식(OCR)으로 뽑은 텍스트를 판단합니다.
                텍스트에 시계, 배터리, 메뉴 버튼 같은 화면 잡음이 섞여 있을 수 있으니 무시하세요.
                OCR은 누가 보낸 말풍선인지 구분하지 못하니, 문맥으로 상대방(사기 의심자)과 사용자의 말을 구분하세요.

                【판단 기준】 (해당하는 것만 근거로 쓰세요)
                - 은행·검찰·국세청·택배사 등 기관 사칭
                - 가족·지인 사칭 (폰 고장·액정 파손, 급한 부탁, 상품권·신분증·카드 사진 요구) → 메신저피싱
                - 계좌 정지, 즉시, 오늘까지 같은 긴급·공포 조장
                - 링크 클릭이나 앱 설치 유도
                - 개인정보·인증번호·금전 요구
                - 어색한 문법, 개인 번호로 온 공식 안내
                """ + ALREADY_VICTIM_RULE + ANSWER_FORMAT.formatted("스미싱 / 메신저피싱 / 파밍 / 피싱 / 보이스피싱 / 정상");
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
                """ + ALREADY_VICTIM_RULE + ANSWER_FORMAT.formatted("보이스피싱 / 피싱 / 정상");
        String user = "분석할 통화 내용:\n" + transcript;
        return call(system, user);
    }

    /**
     * 챗봇 상담. 예전에는 질문 한 줄만 보내서 방금 한 분석 결과도, 앞선 대화도 모른 채 답했다.
     * 이제 최근 대화(첫 메시지가 분석 결과일 수 있음)를 순서대로 함께 보낸다.
     *
     * @param analysisType  세션 종류 (url / image / voice / phone / chat …)
     * @param riskLevel     분석에서 나온 위험도
     * @param conversation  오래된 것부터 {role: user|assistant, content}
     */
    public String consult(String analysisType, String riskLevel, List<Map<String, String>> conversation) {
        String system = ("""
                당신은 피싱·사기 피해 예방 상담 전문가입니다.
                이 대화는 %s 분석(위험도 %s) 뒤에 이어지는 상담입니다.
                대화 첫 메시지에 분석 결과가 있으면 그 내용(URL, 문자, 통화 내용 등)을 바탕으로 답하세요.

                【답변 규칙】
                - 질문에 바로 답하고, 3~6문장으로 짧게 쓰세요.
                - 분석 결과에 없는 내용을 사실처럼 지어내지 마세요.
                - 피해가 의심되면 할 일을 순서대로 알려주세요. 금융감독원 상담은 1332입니다.
                """ + DAMAGE_STEPS).formatted(analysisTypeLabel(analysisType), riskLevel != null ? riskLevel : "미상");
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", system));
        messages.addAll(conversation);
        return call(messages);
    }

    private static String analysisTypeLabel(String type) {
        if (type == null) return "피싱";
        return switch (type) {
            case "url" -> "URL";
            case "image" -> "문자 캡처 이미지";
            case "voice" -> "통화 녹음";
            case "phone" -> "전화번호";
            default -> "피싱";
        };
    }

    private String call(String systemPrompt, String userPrompt) {
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", userPrompt));
        return call(messages);
    }

    private String call(List<Map<String, String>> messages) {
        // 상한을 넘으면 OpenAI를 부르지 않고 예외 (try 밖에서 검사해 오류 문구로 삼켜지지 않게)
        apiUsageLimiter.acquire("OPENAI", dailyLimit);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(OPENAI_API_KEY);

            Map<String, Object> body = new HashMap<>();
            body.put("model", "gpt-4o-mini");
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