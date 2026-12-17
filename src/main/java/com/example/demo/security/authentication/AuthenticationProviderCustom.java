package com.example.demo.security.authentication;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 직접 구현한 인증 로직.
 * AuthenticationProvider 빈이 하나만 있으면 Spring Security 가 전역 AuthenticationManager 에 자동 등록한다.
 * (이 경우 기본 DaoAuthenticationProvider 는 만들어지지 않는다)
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class AuthenticationProviderCustom implements AuthenticationProvider {

    private final UserDetailsServiceCustom userDetailsServiceCustom;
    private final PasswordEncoder passwordEncoder;

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String username = authentication.getName();
        String rawPassword = (String) authentication.getCredentials();

        log.info("인증 시도 - username : {}", username);
        log.info("인증 시도 - rawPassword : {}", rawPassword);

        // DB에서 사용자 조회 (없으면 UsernameNotFoundException 발생)
        UserDetails userDetails = userDetailsServiceCustom.loadUserByUsername(username);
        log.info("userDetails ::: {}", userDetails);

        // 1) 비밀번호 검증
        //    비밀번호를 먼저 확인하므로, 비밀번호를 모르는 사람에게는 계정 잠김/비활성 여부가 노출되지 않는다.
        if (!passwordEncoder.matches(rawPassword, userDetails.getPassword())) {
            log.warn("[CustomAuthenticationProvider] 비밀번호 불일치 - username : {}", username);
            throw new BadCredentialsException("비밀번호가 일치하지 않습니다.");
        }

        // 2) 계정 잠금 검증 - isAccountNonLocked() : true = 잠기지 않음, false = 잠김
        if (!userDetails.isAccountNonLocked()) {
            log.warn("[CustomAuthenticationProvider] 계정 잠김 - username : {}", username);
            throw new LockedException("계정이 잠겨 있습니다.");
        }

        // 3) 계정 활성화 검증 - isEnabled() : true = 활성, false = 비활성
        if (!userDetails.isEnabled()) {
            log.warn("[CustomAuthenticationProvider] 계정 비활성화 - username : {}", username);
            throw new DisabledException("계정이 비활성화 되어 있습니다.");
        }

        log.info("[CustomAuthenticationProvider] 인증 성공 - username : {}", username);

        // 인증 완료 토큰 반환 (3개 인자 생성자 = authenticated=true)
        // credentials 를 null 로 넘겨 토큰에 평문 비밀번호가 남지 않게 한다.
        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }
    
    
    // Provider가 "나는 이런 종류의 토큰만 처리할 수 있다"고 알려 주는 메서드입니다.
    // 로그인 방식에 따라서 필터가 만드는 토큰이 다름
    // UsernamePasswordAuthenticationToken 클래스 또는 클래스의 자식 이면 처리
    @Override
    public boolean supports(Class<?> authentication) {
    	log.info("supports ::: {}",authentication);
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
