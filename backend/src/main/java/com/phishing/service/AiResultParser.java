package com.phishing.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 분석 답변에서 위험도·피싱 종류를 꺼내는 공통 판정기.
 *
 * 예전에는 답변 전체에서 단어("HIGH", "높은", "스미싱" 등)를 찾아 판정해서
 * "신뢰도가 높은 도메인"처럼 안전하다는 설명도 HIGH로 뒤집히는 문제가 있었다.
 * 그래서 프롬프트로 "위험도: X", "피싱 종류: X" 줄을 반드시 쓰게 하고, 그 줄만 읽는다.
 */
public final class AiResultParser {

    private AiResultParser() {}

    // "위험도: HIGH", "**위험도**: **HIGH**", "위험도 : high" 모두 허용
    private static final Pattern RISK_LINE = Pattern.compile(
            "위험도\\s*\\**\\s*[:：]\\s*\\**\\s*(SAFE|LOW|MEDIUM|HIGH|CRITICAL)",
            Pattern.CASE_INSENSITIVE);

    // "피싱 종류: 스미싱", "**피싱 종류**: 정상" → 줄 끝까지
    private static final Pattern TYPE_LINE = Pattern.compile(
            "피싱\\s*종류\\s*\\**\\s*[:：]\\s*\\**\\s*([^\\r\\n*]+)");

    /** "위험도: X" 줄의 값. 그 줄이 없으면 판단 보류로 MEDIUM */
    public static String riskLevel(String aiResult) {
        if (aiResult == null) return "MEDIUM";
        Matcher m = RISK_LINE.matcher(aiResult);
        return m.find() ? m.group(1).toUpperCase() : "MEDIUM";
    }

    /** "피싱 종류: X" 줄의 값을 표준 이름으로. 그 줄이 없으면 "기타" */
    public static String phishingType(String aiResult) {
        if (aiResult == null) return "기타";
        Matcher m = TYPE_LINE.matcher(aiResult);
        if (!m.find()) return "기타";
        String value = m.group(1).trim();
        if (value.contains("보이스")) return "보이스피싱";
        if (value.contains("스미싱")) return "스미싱";
        if (value.contains("파밍")) return "파밍";
        if (value.contains("정상") || value.contains("없음")) return "정상";
        if (value.contains("피싱")) return "피싱";
        return "기타";
    }
}
