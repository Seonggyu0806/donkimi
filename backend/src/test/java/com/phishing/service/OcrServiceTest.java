package com.phishing.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * OCR 화면 잡음 제거 단위 테스트.
 * 상태표시줄·말풍선 시각처럼 잡음으로만 된 줄은 빼고, 실제 문자 내용은 하나도 잃지 않는지 검증한다.
 */
class OcrServiceTest {

    @Test
    @DisplayName("상태표시줄 시간·배터리·통신, 말풍선 시각, 안 읽은 수 줄을 뺀다")
    void removesStatusBarAndTimestamps() {
        String ocr = """
                오후 3:24
                LTE 85%
                <
                1588-1234
                [Web발신]
                [CJ대한통운] 주소지 불명으로 배송이 보류되었습니다.
                http://cj-delivery.top/a1
                오후 3:25
                1
                """;
        assertThat(OcrService.removeScreenNoise(ocr)).isEqualTo("""
                1588-1234
                [Web발신]
                [CJ대한통운] 주소지 불명으로 배송이 보류되었습니다.
                http://cj-delivery.top/a1""");
    }

    @Test
    @DisplayName("붙어 쓴 시간(오후5:26)과 채팅방 상단 아이콘(Q ≡)도 뺀다 (실제 카카오톡 캡처에서 남았던 잡음)")
    void removesAttachedTimeAndHeaderIcons() {
        String ocr = """
                ←우리딸
                Q ≡
                알았어.
                오후5:26
                엄마 주민등록증 사진 보내주면 신청해볼게
                """;
        assertThat(OcrService.removeScreenNoise(ocr)).isEqualTo("""
                ←우리딸
                알았어.
                엄마 주민등록증 사진 보내주면 신청해볼게""");
    }

    @Test
    @DisplayName("잡음 토큰이 섞여 있어도 글자가 있는 줄은 그대로 둔다")
    void keepsLinesWithRealText() {
        String ocr = "12:30 PM 5G\n오후 3:24 국민은행\n고객님 계좌가 100% 정지됩니다";
        assertThat(OcrService.removeScreenNoise(ocr))
                .isEqualTo("오후 3:24 국민은행\n고객님 계좌가 100% 정지됩니다");
    }

    @Test
    @DisplayName("빈 값·잡음만 있는 화면은 빈 문자열 (→ AI로 보내지 않음)")
    void emptyOrOnlyNoise() {
        assertThat(OcrService.removeScreenNoise(null)).isEmpty();
        assertThat(OcrService.removeScreenNoise("오전 9:01\nWi-Fi 100%\n\n...")).isEmpty();
    }
}
