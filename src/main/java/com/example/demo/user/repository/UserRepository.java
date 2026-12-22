package com.example.demo.user.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.demo.user.entity.UserEntity;

public interface UserRepository extends JpaRepository<UserEntity, Long> {
	Optional<UserEntity> findByUsername(String username);

	boolean existsByUsername(String username);
	
	// 로그인실패 횟수 증가
	@Modifying
	@Query("update UserEntity u set u.failedCount = u.failedCount + 1 where u.username = :username")
	void increaseFailedCount(@Param("username") String username);
	
	// 로그인실패로 인해 계정 잠금
	@Modifying
	@Query("update UserEntity u set u.locked = true where u.username = :username and u.failedCount >= :max")
	int lockIfExceeded(@Param("username") String username, @Param("max") int max);

	// 로그인실패 횟수 초기화
	@Modifying
	@Query("update UserEntity u set u.failedCount = 0 where u.username = :username")
	void resetFailedCount(@Param("username") String username);
	
	// 계정 잠금 해제 + 실패 횟수 초기화
	@Modifying
	@Query("update UserEntity u set u.locked = false, u.failedCount = 0 where u.id = :id")
	int unlock(@Param("id") Long id);
	
	
}
