package com.phishing.service;

import com.phishing.domain.AnalysisHistory;
import com.phishing.repository.UrlAnalysisRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class VoiceAnalysisService {

    private final SttService sttService;
    private final OpenAiService openAiService;
    private final UrlAnalysisRepository urlAnalysisRepository;

    static final String NO_SPEECH_MESSAGE = "음성에서 말소리를 인식하지 못했어요. 통화 녹음 파일이 맞는지 확인해 주세요.";

    // 여러 통화 파일을 합쳐서 AI에게 한 번에 분석
    public Map<String, Object> analyzeVoices(List<MultipartFile> audioFiles, Long userId) {
        if (audioFiles == null || audioFiles.isEmpty()) {
            Map<String, Object> error = new HashMap<>();
            error.put("error", "음성 파일이 없습니다.");
            return error;
        }

        // 각 파일 STT 변환 후 합치기
        StringBuilder combinedText = new StringBuilder();
        List<String> fileNames = new ArrayList<>();
        for (int i = 0; i < audioFiles.size(); i++) {
            MultipartFile file = audioFiles.get(i);
            // STT 실패는 예외로 올라오므로(→ 503) 여기서는 말소리가 없는 빈 결과만 건너뜀
            String text = sttService.transcribeAudio(file);
            if (text != null && !text.isBlank()) {
                if (combinedText.length() > 0) combinedText.append("\n---\n");
                combinedText.append("[통화 ").append(i + 1).append("]\n").append(text);
            }
            fileNames.add(file.getOriginalFilename());
        }

        if (combinedText.length() == 0) {
            Map<String, Object> error = new HashMap<>();
            error.put("error", NO_SPEECH_MESSAGE);
            return error;
        }

        String extractedText = combinedText.toString();
        String aiResult = openAiService.analyzeVoice(extractedText);
        String riskLevel = parseRiskLevel(aiResult);
        String phishingType = parsePhishingType(aiResult);

        Map<String, Object> response = new HashMap<>();
        response.put("convertedText", extractedText);
        response.put("riskLevel", riskLevel);
        response.put("phishingType", phishingType);
        response.put("message", AiResultParser.body(aiResult)); // 화면용: 위험도 줄 제외 (이력에는 원문 저장)

        if (userId != null) {
            try {
                AnalysisHistory history = new AnalysisHistory();
                history.setUserId(userId);
                history.setType("VOICE");
                history.setTarget(String.join(", ", fileNames));
                history.setRiskLevel(riskLevel);
                history.setPhishingType(phishingType);
                history.setAiResult(aiResult);
                history.setAnalyzedAt(LocalDateTime.now());
                urlAnalysisRepository.save(history);
            } catch (Exception e) {
                System.err.println("음성 분석 이력 DB 저장 실패: " + e.getMessage());
            }
        }

        return response;
    }

    public Map<String, Object> analyzeVoice(MultipartFile audioFile, Long userId) {
        Map<String, Object> response = new HashMap<>();

        String extractedText = sttService.transcribeAudio(audioFile);

        if (extractedText == null || extractedText.isBlank()) {
            response.put("error", NO_SPEECH_MESSAGE);
            return response;
        }

        String aiResult = openAiService.analyzeVoice(extractedText);

        String riskLevel = parseRiskLevel(aiResult);
        String phishingType = parsePhishingType(aiResult);

        response.put("convertedText", extractedText);
        response.put("riskLevel", riskLevel);
        response.put("phishingType", phishingType);
        response.put("message", AiResultParser.body(aiResult)); // 화면용: 위험도 줄 제외 (이력에는 원문 저장)

        if (userId != null) {
            try {
                AnalysisHistory history = new AnalysisHistory();
                history.setUserId(userId);
                history.setType("VOICE");
                history.setTarget(audioFile.getOriginalFilename());
                history.setRiskLevel(riskLevel);
                history.setPhishingType(phishingType);
                history.setAiResult(aiResult);
                history.setAnalyzedAt(LocalDateTime.now());
                urlAnalysisRepository.save(history);
            } catch (Exception e) {
                System.err.println("음성 분석 이력 DB 저장 실패: " + e.getMessage());
            }
        }

        return response;
    }

    private String parseRiskLevel(String text) {
        return AiResultParser.riskLevel(text); // '위험도:' 줄만 읽음
    }

    private String parsePhishingType(String text) {
        return AiResultParser.phishingType(text); // '피싱 종류:' 줄만 읽음
    }
}