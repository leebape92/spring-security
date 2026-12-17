package com.example.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.user.dto.SignupRequest;
import com.example.demo.user.entity.UserEntity;
import com.example.demo.user.exception.DuplicateUsernameException;
import com.example.demo.user.repository.UserRepository;
import com.example.demo.user.service.UserService;

@SpringBootTest     // 스프링 컨텍스트 전체 실행
@ActiveProfiles("local") // application-local.yml 사용 (dev → local 로 파일명이 바뀜)
@Transactional      // 테스트 후 롤백 → 같은 아이디로 반복 실행해도 유니크 제약에 걸리지 않음
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserService userService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void saveTest() {
        UserEntity userEntity = new UserEntity();
        userEntity.setUsername("test218");
        userEntity.setPassword(passwordEncoder.encode("1234"));
        userEntity.setRole("ROLE_USER");

        userRepository.save(userEntity);

        UserEntity savedUser = userRepository.findByUsername("test218").orElseThrow();
        assertEquals("test218", savedUser.getUsername());
    }

    @Test
    void signupEncodesPasswordAndSetsDefaultRole() {
        userService.signup(new SignupRequest("signup_test", "password123", "password123"));

        UserEntity saved = userRepository.findByUsername("signup_test").orElseThrow();
        assertEquals(UserService.DEFAULT_ROLE, saved.getRole());
        assertTrue(passwordEncoder.matches("password123", saved.getPassword()));
    }

    @Test
    void signupRejectsDuplicateUsername() {
        userService.signup(new SignupRequest("dup_test", "password123", "password123"));

        assertThrows(DuplicateUsernameException.class,
                () -> userService.signup(new SignupRequest("dup_test", "password456", "password456")));
    }
}
