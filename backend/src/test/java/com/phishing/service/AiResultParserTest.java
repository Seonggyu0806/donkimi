package com.phishing.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 답변 판정기 단위 테스트.
 * "위험도:", "피싱 종류:" 줄만 보고 판정하는지, 본문 단어에 속지 않는지 검증한다.
 */
class AiResultParserTest {

    @Test
    @DisplayName("본문에 '높은'·'HIGH'가 있어도 '위험도: SAFE' 줄을 따른다 (기존 버그)")
    void safeLine_winsOverBodyWords() {
        String ai = """
                위험도: SAFE
                신뢰도가 높은 공식 도메인이며 HIGH 수준의 보안 인증서를 사용합니다.
                피싱 종류: 정상
                """;
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("SAFE");
        assertThat(AiResultParser.phishingType(ai)).isEqualTo("정상");
    }

    @Test
    @DisplayName("마크다운 굵게 표시가 있어도 읽는다")
    void markdownBold_isParsed() {
        String ai = "**위험도**: **CRITICAL**\n근거...\n**피싱 종류**: 스미싱";
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("CRITICAL");
        assertThat(AiResultParser.phishingType(ai)).isEqualTo("스미싱");
    }

    @Test
    @DisplayName("본문에 '스미싱'이 나와도 피싱 종류 줄이 보이스피싱이면 보이스피싱")
    void typeLine_winsOverBodyWords() {
        String ai = "위험도: high\n문자(스미싱)가 아니라 전화로 접근했습니다.\n피싱 종류: 보이스 피싱";
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("HIGH");
        assertThat(AiResultParser.phishingType(ai)).isEqualTo("보이스피싱");
    }

    @Test
    @DisplayName("피싱 종류 '메신저피싱'(가족·지인 사칭)을 읽는다")
    void messengerPhishing_isParsed() {
        assertThat(AiResultParser.phishingType("위험도: CRITICAL\n피싱 종류: 메신저피싱")).isEqualTo("메신저피싱");
        assertThat(AiResultParser.phishingType("피싱 종류: 메신저 피싱")).isEqualTo("메신저피싱");
    }

    @Test
    @DisplayName("형식 줄이 없으면 MEDIUM·기타로 판단을 보류한다")
    void missingLines_fallBack() {
        String ai = "AI 분석 중 오류가 발생했습니다: 401 Unauthorized";
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("MEDIUM");
        assertThat(AiResultParser.phishingType(ai)).isEqualTo("기타");
        assertThat(AiResultParser.riskLevel(null)).isEqualTo("MEDIUM");
    }

    @Test
    @DisplayName("'할 일:' 줄을 권고 문구로 읽고, 없으면 null")
    void actionLine_isParsed() {
        String ai = """
                위험도: HIGH
                요약: 택배사를 사칭해 링크 클릭을 유도하는 문자입니다.
                근거:
                - "주소지 확인 바랍니다" 문구와 단축 링크
                **할 일**: 링크를 누르지 말고 문자를 삭제하세요.
                피싱 종류: 스미싱
                """;
        assertThat(AiResultParser.action(ai)).isEqualTo("링크를 누르지 말고 문자를 삭제하세요.");
        assertThat(AiResultParser.action("위험도: SAFE\n요약: 공식 도메인입니다.")).isNull();
        assertThat(AiResultParser.action(null)).isNull();
    }

    @Test
    @DisplayName("화면용 본문은 '위험도:' 줄만 빼고 나머지는 그대로 둔다")
    void body_removesOnlyRiskLine() {
        String ai = "**위험도**: HIGH\n요약: 사칭 문자입니다.\n할 일: 삭제하세요.\n피싱 종류: 스미싱";
        assertThat(AiResultParser.body(ai))
                .isEqualTo("요약: 사칭 문자입니다.\n할 일: 삭제하세요.\n피싱 종류: 스미싱");
        // 판정은 원문으로 하므로 본문에서 위험도 줄이 빠져도 영향 없음
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("HIGH");
        assertThat(AiResultParser.body(null)).isEmpty();
    }
}
