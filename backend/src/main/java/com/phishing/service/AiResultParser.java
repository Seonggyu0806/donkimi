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

    // "할 일: 링크를 누르지 마세요." → 줄 끝까지
    private static final Pattern ACTION_LINE = Pattern.compile(
            "할\\s*일\\s*\\**\\s*[:：]\\s*\\**\\s*([^\\r\\n]+)");

    // 화면에 보여줄 때 뺄 줄 (위험도는 웹·앱이 "위험도: 높음"처럼 따로 보여줘서 영어 값이 중복으로 나왔음)
    private static final Pattern META_LINE = Pattern.compile(
            "^\\s*\\**\\s*위험도\\s*\\**\\s*[:：].*$");

    /** "할 일: X" 줄의 값. 그 줄이 없으면 null */
    public static String action(String aiResult) {
        if (aiResult == null) return null;
        Matcher m = ACTION_LINE.matcher(aiResult);
        if (!m.find()) return null;
        String value = m.group(1).replace("**", "").trim();
        return value.isEmpty() ? null : value;
    }

    /** 화면 표시용 본문: "위험도:" 줄을 뺀 나머지 (판정은 원문으로 따로 함) */
    public static String body(String aiResult) {
        if (aiResult == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : aiResult.split("\\r?\\n")) {
            if (META_LINE.matcher(line).matches()) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(line);
        }
        return sb.toString().strip();
    }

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
        if (value.contains("메신저")) return "메신저피싱";   // 가족·지인 사칭 (카톡 등)
        if (value.contains("보이스")) return "보이스피싱";
        if (value.contains("스미싱")) return "스미싱";
        if (value.contains("파밍")) return "파밍";
        if (value.contains("정상") || value.contains("없음")) return "정상";
        if (value.contains("피싱")) return "피싱";
        return "기타";
    }
}
