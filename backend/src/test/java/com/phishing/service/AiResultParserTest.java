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
    @DisplayName("형식 줄이 없으면 MEDIUM·기타로 판단을 보류한다")
    void missingLines_fallBack() {
        String ai = "AI 분석 중 오류가 발생했습니다: 401 Unauthorized";
        assertThat(AiResultParser.riskLevel(ai)).isEqualTo("MEDIUM");
        assertThat(AiResultParser.phishingType(ai)).isEqualTo("기타");
        assertThat(AiResultParser.riskLevel(null)).isEqualTo("MEDIUM");
    }
}
