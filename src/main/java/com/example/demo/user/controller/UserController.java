package com.example.demo.user.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.user.dto.SignupRequest;
import com.example.demo.user.dto.UserDTO;
import com.example.demo.user.service.UserService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /** 회원가입 API (인증 없이 호출 가능 - SecurityConfig 에서 POST 만 permitAll) */
    @PostMapping("/signup")
    public ResponseEntity<UserDTO> signup(@Valid @RequestBody SignupRequest request) {
        UserDTO saved = userService.signup(request);
        return ResponseEntity.created(URI.create("/user/" + saved.getId())).body(saved); // 201 Created
    }

    /** 사용자 목록 (로그인 필요) */
    @GetMapping("/getUserList")
    public ResponseEntity<List<UserDTO>> getUserList() {
        return ResponseEntity.ok(userService.getUserList());
    }

    /** 사용자 단건 조회 (로그인 필요). GET 요청은 본문(@RequestBody) 대신 경로 변수로 받는다. */
    @GetMapping("/{id}")
    public ResponseEntity<UserDTO> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getUser(id));
    }
}
