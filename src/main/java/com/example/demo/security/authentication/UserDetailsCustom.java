package com.example.demo.security.authentication;

import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.example.demo.user.entity.UserEntity;

import lombok.Getter;

/**
 * Spring Security 가 사용하는 사용자 정보 래퍼.
 * - @Data 를 쓰면 toString() 에 엔티티(비밀번호 해시 포함)가 그대로 찍히므로 @Getter 만 사용한다.
 * - 인증 성공 후 이 객체가 Authentication 의 principal 로 세션(SecurityContext)에 저장된다.
 */
@Getter
public class UserDetailsCustom implements UserDetails {

    private static final long serialVersionUID = 1L;

    private final UserEntity userEntity;

    public UserDetailsCustom(UserEntity userEntity) {
        this.userEntity = userEntity;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(userEntity.getRole()));
    }

    @Override public String getPassword() { return userEntity.getPassword(); }
    @Override public String getUsername() { return userEntity.getUsername(); }

    // 엔티티의 컬럼 값을 그대로 반영한다 (이전에는 항상 true 를 반환해서 잠금/비활성 검사가 동작하지 않았음)
    @Override public boolean isAccountNonLocked() { return !userEntity.isLocked(); }
    @Override public boolean isEnabled() { return userEntity.isEnabled(); }

    // 만료 관련 컬럼은 아직 없으므로 항상 true (UserEntity 의 주석 처리된 필드 참고)
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }

    @Override
    public String toString() {
        return "CustomUserDetails(username=" + getUsername() + ", role=" + userEntity.getRole() + ")";
    }
}
