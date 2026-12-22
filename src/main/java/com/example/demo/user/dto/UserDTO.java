package com.example.demo.user.dto;

import com.example.demo.user.entity.UserEntity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 사용자 조회 응답 DTO
 * - 비밀번호(해시 포함)는 절대 응답에 담지 않는다.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserDTO {

    private Long id;
    private String username;
    private String role;
    private boolean locked;      // 추가
    private int failedCount;     // 추가

    // 엔티티 → DTO 변환
    // 인스턴스 상태가 필요 없는 순수 변환이므로 static 팩토리 메서드가 적절하다.
    public static UserDTO fromUserEntity(UserEntity userEntity) {
        UserDTO userDTO = new UserDTO(
                userEntity.getId(),
                userEntity.getUsername(),
                userEntity.getRole(),
                userEntity.isLocked(),
                userEntity.getFailedCount()
        );
        return userDTO;
    }
}
