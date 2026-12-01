package com.phishing.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.beans.factory.annotation.Value;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OcrService {

    // ⭐ 방금 복사하신 구글 API 키를 여기에 넣어주세요!
    @Value("${google.vision.api.key}")
    private String GOOGLE_API_KEY;

    // Vision은 유료 API라 하루 호출 상한을 둔다 (Render 환경변수 VISION_DAILY_LIMIT로 변경)
    @Value("${google.vision.daily-limit}")
    private int dailyLimit;

    private final ApiUsageLimiter apiUsageLimiter;

    public String extractTextFromImage(MultipartFile file) {
        // 0. 오늘 상한을 넘었으면 구글을 부르지 않고 예외 (아래 try에 잡히지 않도록 밖에서 검사)
        apiUsageLimiter.acquire("VISION_OCR", dailyLimit);

        try {
            // 1. 이미지를 구글이 읽을 수 있는 Base64 암호문으로 변환
            String base64Image = Base64.getEncoder().encodeToString(file.getBytes());
            String apiUrl = "https://vision.googleapis.com/v1/images:annotate?key=" + GOOGLE_API_KEY;

            // 2. 구글에게 글자 인식 요청서 작성
            Map<String, Object> request = new HashMap<>();
            Map<String, Object> image = new HashMap<>();
            image.put("content", base64Image);

            // DOCUMENT_TEXT_DETECTION: 문단·줄 순서를 지켜서 읽음 (TEXT_DETECTION은 화면 글자를 뒤섞어 읽었음). 가격은 같음
            Map<String, Object> feature = new HashMap<>();
            feature.put("type", "DOCUMENT_TEXT_DETECTION");

            Map<String, Object> requestItem = new HashMap<>();
            requestItem.put("image", image);
            requestItem.put("features", new Object[]{feature});
            requestItem.put("imageContext", Map.of("languageHints", List.of("ko", "en"))); // 한국어 문자 위주

            request.put("requests", new Object[]{requestItem});

            // 3. 구글에 전송! (우체부 역할)
            HttpHeaders headers = new HttpHeaders();
            headers.set("Content-Type", "application/json");
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            RestTemplate restTemplate = new RestTemplate();
            ResponseEntity<Map> response = restTemplate.exchange(apiUrl, HttpMethod.POST, entity, Map.class);

            // 4. 받아온 결과물에서 진짜 '글자'만 쏙 뽑아내기
            Map<String, Object> body = response.getBody();
            List<Map<String, Object>> responses = (List<Map<String, Object>>) body.get("responses");

            // 사진에 글자가 아예 없으면 빈 문자열 (안내 문구를 돌려주면 그 문구가 AI 분석으로 넘어감)
            if (responses.isEmpty() || !responses.get(0).containsKey("fullTextAnnotation")) {
                return "";
            }

            Map<String, Object> fullTextAnnotation = (Map<String, Object>) responses.get(0).get("fullTextAnnotation");
            return removeScreenNoise((String) fullTextAnnotation.get("text"));

        } catch (Exception e) {
            throw new ExternalApiException("이미지 글자 인식 서비스에 잠시 문제가 있어요. 잠시 후 다시 시도해 주세요.", e);
        }
    }

    // 화면 캡처 잡음 한 덩어리: 시간(오후 3:24, 오후3:24, 12:30 PM), 배터리(85%), 통신(LTE, 5G, Wi-Fi),
    // 숫자 1~2자리(안 읽은 수), 영문 한 글자(검색 돋보기 "Q" 같은 아이콘), 기호만
    private static final Pattern NOISE_TOKEN = Pattern.compile(
            "^(오전|오후|AM|PM|(오전|오후)?\\d{1,2}:\\d{2}|\\d{1,3}%|VoLTE|LTE\\+?|[2-5]G\\+?|Wi-?Fi|\\d{1,2}|[A-Za-z]|[^\\p{L}\\p{N}]+)$",
            Pattern.CASE_INSENSITIVE);

    /**
     * 상태표시줄 시간·배터리, 말풍선 옆 시각, 안 읽은 수처럼 잡음으로만 이뤄진 줄을 뺀다.
     * 줄에 글자가 하나라도 섞여 있으면(예: "오후 3:24 국민은행") 그대로 둔다.
     */
    static String removeScreenNoise(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : text.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || isNoiseLine(trimmed)) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(trimmed);
        }
        return sb.toString();
    }

    private static boolean isNoiseLine(String line) {
        for (String token : line.split("\\s+")) {
            if (!NOISE_TOKEN.matcher(token).matches()) return false;
        }
        return true;
    }
}