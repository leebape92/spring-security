package com.example.demo.login.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    private static final int MAX_FAILED_COUNT = 5;
    private final UserRepository userRepository;
    
    // 로그인 실패
    @Transactional
    public void loginFailed(String username) {
        userRepository.increaseFailedCount(username);
        userRepository.lockIfExceeded(username, MAX_FAILED_COUNT);
    }
    
    // 로그인 성공
    @Transactional
    public void loginSucceeded(String username) {
        userRepository.resetFailedCount(username);
    }
    
    // 계정 해제
    @Transactional
    public void unlock(Long id) {
        userRepository.unlock(id);
    }
}