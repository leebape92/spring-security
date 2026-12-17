package com.example.demo.user.exception;

public class UserNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UserNotFoundException(Long id) {
        super("사용자를 찾을 수 없습니다: id=" + id);
    }
}
