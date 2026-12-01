package com.phishing.service;

import com.phishing.repository.UrlAnalysisRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 음성 분석 서비스 단위 테스트.
 * 말소리가 없는 파일이나 STT 실패가 AI 분석·이력 저장으로 흘러가지 않는지 검증한다.
 */
@ExtendWith(MockitoExtension.class)
class VoiceAnalysisServiceTest {

    @Mock SttService sttService;
    @Mock OpenAiService openAiService;
    @Mock UrlAnalysisRepository urlAnalysisRepository;
    @InjectMocks VoiceAnalysisService service;

    @Test
    @DisplayName("말소리가 없으면 안내 오류를 돌려주고 OpenAI는 부르지 않는다")
    void analyzeVoices_noSpeech_returnsErrorWithoutOpenAi() {
        MultipartFile file = mock(MultipartFile.class);
        when(sttService.transcribeAudio(file)).thenReturn("  ");

        Map<String, Object> result = service.analyzeVoices(List.of(file), 1L);

        assertThat(result.get("error")).isEqualTo(VoiceAnalysisService.NO_SPEECH_MESSAGE);
        verify(openAiService, never()).analyzeVoice(anyString());
        verify(urlAnalysisRepository, never()).save(any());
    }

    @Test
    @DisplayName("여러 파일 중 말소리 있는 파일만 AI에 보낸다")
    void analyzeVoices_skipsBlankFiles() {
        MultipartFile silent = mock(MultipartFile.class);
        MultipartFile call = mock(MultipartFile.class);
        when(sttService.transcribeAudio(silent)).thenReturn("");
        when(sttService.transcribeAudio(call)).thenReturn("검찰청 수사관입니다 계좌가 범죄에 연루되었습니다");
        when(openAiService.analyzeVoice(anyString())).thenReturn("위험도: HIGH\n근거\n피싱 종류: 보이스피싱");

        Map<String, Object> result = service.analyzeVoices(List.of(silent, call), null);

        verify(openAiService).analyzeVoice("[통화 2]\n검찰청 수사관입니다 계좌가 범죄에 연루되었습니다");
        assertThat(result.get("riskLevel")).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("STT가 실패하면 외부 API 예외가 올라가고 OpenAI·이력 저장은 하지 않는다")
    void analyzeVoices_sttFails_propagates() {
        MultipartFile file = mock(MultipartFile.class);
        when(sttService.transcribeAudio(file))
                .thenThrow(new ExternalApiException("음성 인식 서비스에 잠시 문제가 있어요.", new RuntimeException()));

        assertThatThrownBy(() -> service.analyzeVoices(List.of(file), 1L))
                .isInstanceOf(ExternalApiException.class);
        verify(openAiService, never()).analyzeVoice(anyString());
        verify(urlAnalysisRepository, never()).save(any());
    }
}
