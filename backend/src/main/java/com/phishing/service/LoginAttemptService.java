package com.phishing.service;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 로그인 비밀번호 무차별 대입 방지.
 * 같은 계정(이메일·관리자 아이디)으로 10분 안에 5번 틀리면 10분 동안 비밀번호 로그인을 잠근다.
 *
 * 기록은 서버 메모리에 둔다 (재시작되면 초기화). 무차별 대입은 짧은 시간에 몰아서 하는 공격이라
 * 이 정도로 충분하고, DB를 쓰지 않아 단순하다.
 */
@Service
public class LoginAttemptService {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(10);   // 이 시간 안의 실패만 센다
    static final Duration LOCK = Duration.ofMinutes(10);     // 잠금 시간

    private final Clock clock;
    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();

    private record Attempt(int failures, Instant firstFailureAt, Instant lockedUntil) {}

    public LoginAttemptService() {
        this(Clock.systemUTC());
    }

    LoginAttemptService(Clock clock) {   // 테스트에서 시간을 직접 움직이기 위한 생성자
        this.clock = clock;
    }

    /** 잠겨 있으면 예외. 비밀번호를 확인하기 전에 부른다 */
    public void checkNotLocked(String key) {
        Attempt a = attempts.get(normalize(key));
        Instant now = clock.instant();
        if (a != null && a.lockedUntil() != null && now.isBefore(a.lockedUntil())) {
            long minutes = Math.max(1, Duration.between(now, a.lockedUntil()).toMinutes() + 1);
            throw new TooManyAttemptsException(minutes);
        }
    }

    /** 비밀번호(또는 계정)가 틀렸을 때 */
    public void recordFailure(String key) {
        Instant now = clock.instant();
        attempts.compute(normalize(key), (k, a) -> {
            // 처음이거나, 지난 실패가 오래됐거나, 잠금이 풀린 뒤면 새로 센다
            if (a == null || now.isAfter(a.firstFailureAt().plus(WINDOW))
                    || (a.lockedUntil() != null && !now.isBefore(a.lockedUntil()))) {
                a = new Attempt(0, now, null);
            }
            int failures = a.failures() + 1;
            Instant lockedUntil = failures >= MAX_FAILURES ? now.plus(LOCK) : null;
            return new Attempt(failures, a.firstFailureAt(), lockedUntil);
        });
        cleanUpIfLarge(now);
    }

    /** 로그인 성공 → 기록 삭제 */
    public void recordSuccess(String key) {
        attempts.remove(normalize(key));
    }

    private String normalize(String key) {
        return key == null ? "" : key.trim().toLowerCase();
    }

    // 없는 이메일로 계속 시도하면 기록이 쌓이므로, 많아지면 만료된 것을 정리
    private void cleanUpIfLarge(Instant now) {
        if (attempts.size() < 10_000) return;
        attempts.entrySet().removeIf(e -> {
            Attempt a = e.getValue();
            boolean lockOver = a.lockedUntil() == null || now.isAfter(a.lockedUntil());
            return lockOver && now.isAfter(a.firstFailureAt().plus(WINDOW));
        });
    }

    /** 잠긴 상태에서 로그인 시도 */
    public static class TooManyAttemptsException extends RuntimeException {
        public TooManyAttemptsException(long minutes) {
            super("로그인 시도가 너무 많아요. " + minutes + "분 뒤에 다시 시도해 주세요.");
        }
    }
}
