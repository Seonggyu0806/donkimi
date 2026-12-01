package com.phishing.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 회원가입·로그인 요청의 서버 측 입력 검사 단위 테스트.
 * 웹 화면을 거치지 않고 API를 직접 불러도 잘못된 값이 통과하지 않아야 한다.
 */
class UserDtoValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private UserDto.JoinRequest join(String email, String password, String nickname) {
        UserDto.JoinRequest req = new UserDto.JoinRequest();
        ReflectionTestUtils.setField(req, "email", email);
        ReflectionTestUtils.setField(req, "password", password);
        ReflectionTestUtils.setField(req, "nickname", nickname);
        return req;
    }

    private String firstMessage(Set<? extends ConstraintViolation<?>> violations) {
        return violations.iterator().next().getMessage();
    }

    @Test
    @DisplayName("정상 값은 통과한다")
    void valid_passes() {
        assertThat(validator.validate(join("user@example.com", "password123", "돈킴이"))).isEmpty();
    }

    @Test
    @DisplayName("빈 비밀번호는 거절된다 (기존에는 API 직접 호출 시 통과)")
    void emptyPassword_isRejected() {
        assertThat(validator.validate(join("user@example.com", "", "돈킴이"))).isNotEmpty();
    }

    @Test
    @DisplayName("8자 미만 비밀번호는 거절된다")
    void shortPassword_isRejected() {
        var v = validator.validate(join("user@example.com", "1234567", "돈킴이"));
        assertThat(v).hasSize(1);
        assertThat(firstMessage(v)).contains("8자 이상");
    }

    @Test
    @DisplayName("이메일 형식이 아니면 거절된다")
    void invalidEmail_isRejected() {
        var v = validator.validate(join("not-an-email", "password123", "돈킴이"));
        assertThat(v).hasSize(1);
        assertThat(firstMessage(v)).contains("이메일");
    }

    @Test
    @DisplayName("21자 이상 닉네임은 거절된다")
    void longNickname_isRejected() {
        assertThat(validator.validate(join("user@example.com", "password123", "가".repeat(21)))).hasSize(1);
    }

    @Test
    @DisplayName("로그인은 빈 이메일·비밀번호를 거절한다")
    void login_blank_isRejected() {
        UserDto.LoginRequest req = new UserDto.LoginRequest();
        ReflectionTestUtils.setField(req, "email", "");
        ReflectionTestUtils.setField(req, "password", " ");
        assertThat(validator.validate(req)).hasSize(2);
    }
}
