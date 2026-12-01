package com.phishing.service;

import com.phishing.domain.ChatMessage;
import com.phishing.domain.ChatSession;
import com.phishing.repository.ChatMessageRepository;
import com.phishing.repository.ChatSessionRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 챗봇 서비스 단위 테스트.
 * 남의 대화 세션을 조회·이어쓰기·평가할 수 없어야 한다 (세션 주인 확인).
 */
@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock ChatMessageRepository chatMessageRepository;
    @Mock ChatSessionRepository chatSessionRepository;
    @Mock OpenAiService openAiService;
    @InjectMocks ChatService service;

    private static final Long OWNER = 1L;
    private static final Long OTHER = 2L;
    private static final String SESSION_ID = "chat-123";

    private ChatSession sessionOf(Long userId) {
        ChatSession s = new ChatSession();
        s.setSessionId(SESSION_ID);
        s.setUserId(userId);
        s.setRiskLevel("HIGH");
        return s;
    }

    @Test
    @DisplayName("본인 세션의 대화 이력은 조회된다")
    void history_owner_returnsMessages() {
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));
        when(chatMessageRepository.findBySessionIdOrderByTimestampAsc(SESSION_ID)).thenReturn(List.of());

        Map<String, Object> data = service.getHistoryWithRiskLevel(SESSION_ID, OWNER);

        assertThat(data.get("sessionId")).isEqualTo(SESSION_ID);
    }

    @Test
    @DisplayName("남의 세션 대화 이력은 '존재하지 않는 세션'으로 거절된다")
    void history_otherUser_isRejected() {
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));

        assertThatThrownBy(() -> service.getHistoryWithRiskLevel(SESSION_ID, OTHER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("존재하지 않는 세션");
        verify(chatMessageRepository, never()).findBySessionIdOrderByTimestampAsc(anyString());
    }

    @Test
    @DisplayName("남의 세션에 이어쓰기하면 거절되고 메시지 저장·AI 호출이 없다")
    void chat_intoOtherUsersSession_isRejected() {
        when(chatSessionRepository.existsById(SESSION_ID)).thenReturn(true);
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));

        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, "안녕", null, null, null, OTHER))
                .isInstanceOf(IllegalArgumentException.class);
        verify(chatMessageRepository, never()).save(any());
        verify(openAiService, never()).analyzePhishing(anyString());
    }

    @Test
    @DisplayName("빈 메시지는 거절되고 AI를 부르지 않는다")
    void chat_blankMessage_isRejected() {
        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, "   ", null, null, null, OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("메시지를 입력");
        verify(openAiService, never()).analyzePhishing(anyString());
    }

    @Test
    @DisplayName("1000자를 넘는 메시지는 거절된다 (OpenAI 비용 보호)")
    void chat_tooLongMessage_isRejected() {
        String longMessage = "가".repeat(ChatService.MAX_MESSAGE_LENGTH + 1);

        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, longMessage, null, null, null, OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1000자");
        verify(openAiService, never()).analyzePhishing(anyString());
    }

    @Test
    @DisplayName("남의 대화 메시지는 평가할 수 없다")
    void feedback_otherUsersMessage_isRejected() {
        ChatMessage msg = new ChatMessage();
        msg.setSessionId(SESSION_ID);
        when(chatMessageRepository.findById(10L)).thenReturn(Optional.of(msg));
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));

        assertThatThrownBy(() -> service.saveFeedback(10L, true, OTHER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("존재하지 않는 메시지");
        verify(chatMessageRepository, never()).save(any());
    }

    @Test
    @DisplayName("본인 대화 메시지는 평가가 저장된다")
    void feedback_owner_isSaved() {
        ChatMessage msg = new ChatMessage();
        msg.setSessionId(SESSION_ID);
        when(chatMessageRepository.findById(10L)).thenReturn(Optional.of(msg));
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));

        service.saveFeedback(10L, true, OWNER);

        assertThat(msg.getIsHelpful()).isTrue();
        verify(chatMessageRepository).save(msg);
    }
}
