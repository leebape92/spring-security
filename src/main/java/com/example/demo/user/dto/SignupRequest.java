package com.example.demo.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 회원가입 요청 DTO (요청 전용)
 * - 응답용 UserDTO 와 분리해서, 비밀번호가 응답으로 나가는 일이 없도록 한다.
 * - 검증 실패 시 MethodArgumentNotValidException → UserApiExceptionHandler 에서 400 응답
 */
public record SignupRequest(

        @NotBlank(message = "아이디를 입력하세요.")
        @Pattern(regexp = "^[a-zA-Z0-9_]{4,20}$", message = "아이디는 영문, 숫자, _ 조합 4~20자입니다.")
        String username,

        @NotBlank(message = "비밀번호를 입력하세요.")
        @Size(min = 8, max = 64, message = "비밀번호는 8~64자입니다.")
        String password,

        @NotBlank(message = "비밀번호 확인을 입력하세요.")
        String passwordConfirm
) {
}
