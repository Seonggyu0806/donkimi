package com.phishing.repository;

import com.phishing.domain.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    // 시각이 같으면 저장 순서(id)로 (분석 결과 메시지와 첫 질문이 같은 시각에 저장될 수 있음)
    List<ChatMessage> findBySessionIdOrderByTimestampAscIdAsc(String sessionId);

    // 챗봇이 AI에 넘길 최근 대화 (최신순으로 가져와서 서비스에서 뒤집음)
    List<ChatMessage> findTop10BySessionIdOrderByTimestampDescIdDesc(String sessionId);

    void deleteBySessionIdIn(List<String> sessionIds);
    // 회원 탈퇴 시 해당 유저 세션들의 메시지 전체 삭제
}