package com.phishing.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 로그인 시도 제한 단위 테스트.
 * 10분 안에 5번 틀리면 10분 잠금, 성공하면 초기화, 시간이 지나면 풀리는지 검증한다.
 */
class LoginAttemptServiceTest {

    private static final String KEY = "user:test@example.com";

    /** 테스트에서 시간을 직접 움직이는 시계 */
    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-01T00:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    private final MutableClock clock = new MutableClock();
    private final LoginAttemptService service = new LoginAttemptService(clock);

    private void fail(int times) {
        for (int i = 0; i < times; i++) service.recordFailure(KEY);
    }

    @Test
    @DisplayName("4번 틀려도 아직 잠기지 않는다")
    void fourFailures_notLocked() {
        fail(4);
        assertThatCode(() -> service.checkNotLocked(KEY)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("5번 틀리면 잠기고, 안내 메시지에 남은 시간이 나온다")
    void fiveFailures_locked() {
        fail(5);
        assertThatThrownBy(() -> service.checkNotLocked(KEY))
                .isInstanceOf(LoginAttemptService.TooManyAttemptsException.class)
                .hasMessageContaining("분 뒤에 다시 시도");
    }

    @Test
    @DisplayName("이메일 대소문자·공백이 달라도 같은 계정으로 센다")
    void keyIsNormalized() {
        for (int i = 0; i < 5; i++) service.recordFailure("user:Test@Example.com ");
        assertThatThrownBy(() -> service.checkNotLocked(KEY))
                .isInstanceOf(LoginAttemptService.TooManyAttemptsException.class);
    }

    @Test
    @DisplayName("잠금 시간(10분)이 지나면 다시 로그인할 수 있다")
    void lockExpires() {
        fail(5);
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        assertThatCode(() -> service.checkNotLocked(KEY)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("성공하면 실패 기록이 초기화된다")
    void successResets() {
        fail(4);
        service.recordSuccess(KEY);
        fail(4);
        assertThatCode(() -> service.checkNotLocked(KEY)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("10분이 지난 예전 실패는 세지 않는다")
    void oldFailuresExpire() {
        fail(4);
        clock.advance(Duration.ofMinutes(11));
        fail(4);
        assertThatCode(() -> service.checkNotLocked(KEY)).doesNotThrowAnyException();
    }
}
