package com.example.demo.admin;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import com.example.demo.login.service.LoginAttemptService;
import com.example.demo.user.service.UserService;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
@RequestMapping("/admin")
public class AdminController {
	
	private final UserService userService;
    private final LoginAttemptService loginAttemptService;
    
    // 회원 관리 화면
    @GetMapping()
    public String adminPage(Model model) {
        model.addAttribute("users", userService.getUserList());
        return "admin/admin";
    }
    
    // 계정 잠금 해제
    @PostMapping("/users/{id}/unlock")
    public String unlock(@PathVariable Long id) {
        loginAttemptService.unlock(id);
        return "redirect:/admin";
    }
}