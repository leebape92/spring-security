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

    @Transactional
    public void loginFailed(String username) {
        userRepository.increaseFailedCount(username);
        userRepository.lockIfExceeded(username, MAX_FAILED_COUNT);
    }

    @Transactional
    public void loginSucceeded(String username) {
        userRepository.resetFailedCount(username);
    }
}