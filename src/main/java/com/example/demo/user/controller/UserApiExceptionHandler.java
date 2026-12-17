package com.example.demo.user.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.example.demo.user.exception.DuplicateUsernameException;
import com.example.demo.user.exception.UserNotFoundException;

/**
 * UserController 전용 예외 → JSON 응답 변환
 * 응답 형태: { "message": "...", "fieldErrors": { "username": "..." } }
 */
@RestControllerAdvice(assignableTypes = UserController.class)
public class UserApiExceptionHandler {

    // @Valid 검증 실패 → 400
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : e.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return body(HttpStatus.BAD_REQUEST, "입력값을 확인하세요.", fieldErrors);
    }

    // 비밀번호 확인 불일치 등 → 400
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException e) {
        return body(HttpStatus.BAD_REQUEST, e.getMessage(), Map.of("passwordConfirm", e.getMessage()));
    }

    // 아이디 중복 → 409
    // DataIntegrityViolationException: 중복 체크와 저장 사이에 같은 아이디가 먼저 저장된 경우(유니크 제약 위반)
    @ExceptionHandler({ DuplicateUsernameException.class, DataIntegrityViolationException.class })
    public ResponseEntity<Map<String, Object>> handleDuplicate(RuntimeException e) {
        String message = "이미 사용 중인 아이디입니다.";
        return body(HttpStatus.CONFLICT, message, Map.of("username", message));
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(UserNotFoundException e) {
        return body(HttpStatus.NOT_FOUND, e.getMessage(), Map.of());
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus status, String message, Map<String, String> fieldErrors) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        body.put("fieldErrors", fieldErrors);
        return ResponseEntity.status(status).body(body);
    }
}
