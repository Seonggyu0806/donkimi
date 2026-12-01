package com.phishing.service;

import com.phishing.domain.ChatMessage;
import com.phishing.domain.ChatSession;
import com.phishing.dto.ChatResponseDto;
import com.phishing.repository.ChatMessageRepository;
import com.phishing.repository.ChatSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final ChatSessionRepository chatSessionRepository;
    private final OpenAiService openAiService;

    static final int MAX_MESSAGE_LENGTH = 1000;   // 챗봇 메시지 최대 글자 수

    @Transactional
    public ChatResponseDto processAndSaveChat(String sessionId, String userMessage, String type, String riskLevel, String preview, Long userId) {
        // 0. 입력 검사 (빈 메시지 거절, 너무 긴 메시지는 OpenAI 비용 보호를 위해 거절)
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("대화 세션 정보가 없습니다.");
        }
        if (userMessage == null || userMessage.isBlank()) {
            throw new IllegalArgumentException("메시지를 입력해 주세요.");
        }
        if (userMessage.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + MAX_MESSAGE_LENGTH + "자까지 입력할 수 있어요.");
        }

        // 1. 세션(대화방)이 DB에 없으면 신규 생성, 있으면 본인 세션인지 확인 (남의 대화에 이어쓰기 방지)
        if (chatSessionRepository.existsById(sessionId)) {
            findOwnedSession(sessionId, userId);
        } else {
            ChatSession session = new ChatSession();
            session.setSessionId(sessionId);
            session.setUserId(userId);
            session.setType(type != null ? type : "unknown");
            session.setRiskLevel(riskLevel != null ? riskLevel : "SAFE");
            session.setPreview(preview != null ? preview : userMessage);
            session.setCreatedAt(LocalDateTime.now());
            chatSessionRepository.save(session);
        }

        // 2. 유저 메시지 저장
        ChatMessage userMsg = new ChatMessage();
        userMsg.setSessionId(sessionId);
        userMsg.setMessage(userMessage);
        userMsg.setSender("user");
        userMsg.setTimestamp(LocalDateTime.now());
        chatMessageRepository.save(userMsg);

        // 3. AI 응답 생성 및 저장
        String aiReply = openAiService.analyzePhishing(userMessage);

        ChatMessage chatMessage = new ChatMessage();
        chatMessage.setSessionId(sessionId);
        chatMessage.setMessage(aiReply);
        chatMessage.setSender("assistant");
        chatMessage.setTimestamp(LocalDateTime.now());

        ChatMessage savedMessage = chatMessageRepository.save(chatMessage);

        return ChatResponseDto.builder()
                .sessionId(sessionId)
                .chatMessageId(savedMessage.getId())
                .reply(aiReply)
                .riskLevel(riskLevel != null ? riskLevel : "HIGH")
                .build();
    }

    // 유저의 전체 세션 목록 조회 (A번 항목)
    public List<ChatSession> getUserSessions(Long userId) {
        return chatSessionRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    // 채팅 메시지 피드백 저장 (본인 대화의 메시지만)
    @Transactional
    public void saveFeedback(Long chatMessageId, boolean isHelpful, Long userId) {
        ChatMessage message = chatMessageRepository.findById(chatMessageId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 메시지입니다."));
        try {
            findOwnedSession(message.getSessionId(), userId);
        } catch (IllegalArgumentException e) {
            // 남의 메시지도 "없는 메시지"로 응답해 존재 여부를 알려주지 않음
            throw new IllegalArgumentException("존재하지 않는 메시지입니다.");
        }
        message.setIsHelpful(isHelpful);
        chatMessageRepository.save(message);
    }

    // 특정 세션의 메시지 기록과 위험도 조회 (본인 세션만)
    public Map<String, Object> getHistoryWithRiskLevel(String sessionId, Long userId) {
        ChatSession session = findOwnedSession(sessionId, userId);

        List<ChatMessage> messages = chatMessageRepository.findBySessionIdOrderByTimestampAsc(sessionId);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        // 프론트엔드가 기대하는 { role, content, createdAt } 형식으로 변환
        List<Map<String, Object>> formattedMessages = messages.stream().map(m -> {
            Map<String, Object> msg = new HashMap<>();
            msg.put("role", m.getSender());   // "user" 또는 "assistant"
            msg.put("content", m.getMessage());
            msg.put("createdAt", m.getTimestamp() != null ? m.getTimestamp().format(formatter) : "");
            return msg;
        }).collect(Collectors.toList());

        Map<String, Object> data = new HashMap<>();
        data.put("sessionId", sessionId);
        data.put("riskLevel", session.getRiskLevel());
        data.put("messages", formattedMessages);

        return data;
    }

    // 로그인한 유저의 세션만 돌려준다. 없거나 남의 세션이면 똑같이 "존재하지 않는 세션"으로 거절
    private ChatSession findOwnedSession(String sessionId, Long userId) {
        ChatSession session = chatSessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 세션입니다."));
        if (userId == null || !userId.equals(session.getUserId())) {
            throw new IllegalArgumentException("존재하지 않는 세션입니다.");
        }
        return session;
    }
}