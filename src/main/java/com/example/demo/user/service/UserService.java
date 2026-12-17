package com.example.demo.user.service;

import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.user.dto.SignupRequest;
import com.example.demo.user.dto.UserDTO;
import com.example.demo.user.entity.UserEntity;
import com.example.demo.user.exception.DuplicateUsernameException;
import com.example.demo.user.exception.UserNotFoundException;
import com.example.demo.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    /** 회원가입 시 기본 권한. SimpleGrantedAuthority 는 null/빈 문자열을 허용하지 않으므로 반드시 값이 있어야 한다. */
    public static final String DEFAULT_ROLE = "ROLE_USER";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public List<UserDTO> getUserList() {
        return userRepository.findAll().stream()
                .map(UserDTO::fromUserEntity) // Entity → DTO 변환
                .toList();
    }

    public UserDTO getUser(Long id) {
        return userRepository.findById(id)
                .map(UserDTO::fromUserEntity)
                .orElseThrow(() -> new UserNotFoundException(id));
    }

    @Transactional
    public UserDTO signup(SignupRequest request) {
        if (!request.password().equals(request.passwordConfirm())) {
            throw new IllegalArgumentException("비밀번호가 서로 다릅니다.");
        }
        if (userRepository.existsByUsername(request.username())) {
            throw new DuplicateUsernameException(request.username());
        }

        UserEntity userEntity = new UserEntity();
        userEntity.setUsername(request.username());
        userEntity.setPassword(passwordEncoder.encode(request.password())); // BCrypt 해시로 저장
        userEntity.setRole(DEFAULT_ROLE);

        UserEntity saved = userRepository.save(userEntity);
        log.info("[UserService] 회원가입 완료 - username : {}", saved.getUsername());
        return UserDTO.fromUserEntity(saved);
    }
}
