package com.phishing.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

public class UserDto {
    // UserDto 안에 여러 DTO를 static class로 묶어서 관리
    // 관련된 DTO끼리 한 파일에 모아두면 관리가 편함

    @Getter                         // getter 자동 생성
    @NoArgsConstructor              // 빈 생성자 자동 생성
    public static class JoinRequest {
        // 회원가입 요청 DTO
        // POST /api/v1/users 요청 바디
        // 웹 화면 검사와 별개로 서버에서도 검사 (API를 직접 호출하는 경우 대비)

        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "올바른 이메일 형식이 아닙니다.")
        @Size(max = 100, message = "이메일은 100자 이하여야 합니다.")
        private String email;       // 이메일

        @NotBlank(message = "비밀번호를 입력해 주세요.")
        @Size(min = 8, max = 64, message = "비밀번호는 8자 이상 64자 이하여야 합니다.")
        private String password;    // 비밀번호

        @NotBlank(message = "닉네임을 입력해 주세요.")
        @Size(max = 20, message = "닉네임은 20자 이하여야 합니다.")
        private String nickname;    // 닉네임
    }

    @Getter
    @NoArgsConstructor
    public static class LoginRequest {
        // 로그인 요청 DTO
        // POST /api/v1/users/login 요청 바디

        @NotBlank(message = "이메일을 입력해 주세요.")
        private String email;       // 이메일

        @NotBlank(message = "비밀번호를 입력해 주세요.")
        private String password;    // 비밀번호
    }

    @Getter
    @NoArgsConstructor
    public static class LoginResponse {
        // 로그인 응답 DTO
        // 로그인 성공시 반환

        private String accessToken; // JWT 토큰
        private String email;       // 이메일
        private String nickname;    // 닉네임
        private String provider;    // LOCAL | GOOGLE 등 (앱에서 탈퇴 시 비밀번호 입력 필요 여부 판단용)

        public LoginResponse(String accessToken, String email, String nickname, String provider) {
            // 생성자 - 응답 객체 만들 때 사용
            this.accessToken = accessToken;
            this.email = email;
            this.nickname = nickname;
            this.provider = provider;
        }
    }

    @Getter
    @NoArgsConstructor
    public static class JoinResponse {
        // 회원가입 응답 DTO

        private String email;           // 가입한 이메일
        private String nickname;        // 닉네임
        private LocalDateTime createdAt; // 가입 시간

        public JoinResponse(String email, String nickname, LocalDateTime createdAt) {
            this.email = email;
            this.nickname = nickname;
            this.createdAt = createdAt;
        }
    }

    @Getter
    @NoArgsConstructor
    public static class MyInfoResponse {
        // 내 정보 조회 응답 DTO
        // GET /api/v1/users/me 응답

        private String email;            // 이메일
        private String nickname;         // 닉네임
        private String provider;         // LOCAL | GOOGLE 등 (탈퇴 시 비밀번호 입력 필요 여부 판단용)
        private LocalDateTime createdAt; // 가입 시간

        public MyInfoResponse(String email, String nickname, String provider, LocalDateTime createdAt) {
            this.email = email;
            this.nickname = nickname;
            this.provider = provider;
            this.createdAt = createdAt;
        }
    }

    @Getter
    @NoArgsConstructor
    public static class GoogleLoginRequest {
        // 구글 소셜 로그인 요청 DTO
        // POST /api/v1/users/oauth/google 요청 바디

        private String idToken;     // 앱(Google Sign-In)에서 받은 구글 ID 토큰
    }

    @Getter
    @NoArgsConstructor
    public static class WithdrawRequest {
        // 회원 탈퇴 요청 DTO
        // DELETE /api/v1/users/me 요청 바디

        private String password;    // 본인 확인용 비밀번호
    }
}