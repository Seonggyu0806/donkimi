package com.phishing.service;

import com.phishing.domain.ChatMessage;
import com.phishing.domain.ChatSession;
import com.phishing.dto.ChatResponseDto;
import com.phishing.repository.ChatMessageRepository;
import com.phishing.repository.ChatSessionRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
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
        when(chatMessageRepository.findBySessionIdOrderByTimestampAscIdAsc(SESSION_ID)).thenReturn(List.of());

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
        verify(chatMessageRepository, never()).findBySessionIdOrderByTimestampAscIdAsc(anyString());
    }

    @Test
    @DisplayName("남의 세션에 이어쓰기하면 거절되고 메시지 저장·AI 호출이 없다")
    void chat_intoOtherUsersSession_isRejected() {
        when(chatSessionRepository.existsById(SESSION_ID)).thenReturn(true);
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(sessionOf(OWNER)));

        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, "안녕", null, null, null, null, OTHER))
                .isInstanceOf(IllegalArgumentException.class);
        verify(chatMessageRepository, never()).save(any());
        verify(openAiService, never()).consult(any(), any(), any());
    }

    @Test
    @DisplayName("빈 메시지는 거절되고 AI를 부르지 않는다")
    void chat_blankMessage_isRejected() {
        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, "   ", null, null, null, null, OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("메시지를 입력");
        verify(openAiService, never()).consult(any(), any(), any());
    }

    @Test
    @DisplayName("1000자를 넘는 메시지는 거절된다 (OpenAI 비용 보호)")
    void chat_tooLongMessage_isRejected() {
        String longMessage = "가".repeat(ChatService.MAX_MESSAGE_LENGTH + 1);

        assertThatThrownBy(() -> service.processAndSaveChat(SESSION_ID, longMessage, null, null, null, null, OWNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1000자");
        verify(openAiService, never()).consult(any(), any(), any());
    }

    // 저장소 흉내: save한 메시지를 순서대로 모아 두고, 최근 10개 조회 때 최신순으로 돌려준다
    private List<ChatMessage> stubMessageStore() {
        List<ChatMessage> store = new ArrayList<>();
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            store.add(m);
            return m;
        });
        when(chatMessageRepository.findTop10BySessionIdOrderByTimestampDescIdDesc(SESSION_ID)).thenAnswer(inv -> {
            List<ChatMessage> copy = new ArrayList<>(store);
            Collections.reverse(copy);
            return copy.subList(0, Math.min(10, copy.size()));
        });
        return store;
    }

    @Test
    @DisplayName("새 세션 첫 질문: 분석 결과를 첫 메시지로 저장하고, 분석 결과+질문을 순서대로 AI에 보낸다")
    void chat_newSession_savesContextAndSendsIt() {
        when(chatSessionRepository.existsById(SESSION_ID)).thenReturn(false);
        List<ChatMessage> store = stubMessageStore();
        when(openAiService.consult(any(), any(), any())).thenReturn("그 링크는 카카오를 흉내 낸 주소예요.");

        ChatResponseDto res = service.processAndSaveChat(SESSION_ID, "이 링크 왜 위험해?", "url", "HIGH", null,
                "🔍 URL 분석이 완료되었습니다.\n입력 URL: http://kakao-pay-verify.top", OWNER);

        assertThat(store).extracting(ChatMessage::getSender).containsExactly("assistant", "user", "assistant");
        verify(openAiService).consult("url", "HIGH", List.of(
                Map.of("role", "assistant", "content", "🔍 URL 분석이 완료되었습니다.\n입력 URL: http://kakao-pay-verify.top"),
                Map.of("role", "user", "content", "이 링크 왜 위험해?")));
        assertThat(res.getRiskLevel()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("이미 있는 세션에 context가 와도 다시 저장하지 않고, 위험도는 세션 값을 돌려준다 (예전 기본값 HIGH 아님)")
    void chat_existingSession_ignoresContext_usesSessionRisk() {
        ChatSession session = sessionOf(OWNER);
        session.setType("image");
        session.setRiskLevel("LOW");
        when(chatSessionRepository.existsById(SESSION_ID)).thenReturn(true);
        when(chatSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        List<ChatMessage> store = stubMessageStore();
        when(openAiService.consult(any(), any(), any())).thenReturn("답변");

        ChatResponseDto res = service.processAndSaveChat(SESSION_ID, "추가 질문", null, null, null, "다시 온 분석 결과", OWNER);

        assertThat(store).extracting(ChatMessage::getMessage).containsExactly("추가 질문", "답변");
        verify(openAiService).consult(eq("image"), eq("LOW"), any());
        assertThat(res.getRiskLevel()).isEqualTo("LOW");
    }

    @Test
    @DisplayName("분석 결과가 3000자를 넘으면 잘라서 저장한다")
    void chat_longContext_isTruncated() {
        when(chatSessionRepository.existsById(SESSION_ID)).thenReturn(false);
        List<ChatMessage> store = stubMessageStore();
        when(openAiService.consult(any(), any(), any())).thenReturn("답변");

        service.processAndSaveChat(SESSION_ID, "질문", "voice", "MEDIUM", null, "가".repeat(5000), OWNER);

        assertThat(store.get(0).getMessage()).hasSize(ChatService.MAX_CONTEXT_LENGTH);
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
