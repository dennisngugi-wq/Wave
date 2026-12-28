package ddd.wave.repo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import ddd.wave.entity.PasswordResetToken;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {
	Optional<PasswordResetToken> findByTokenHash(String hash);
	List<PasswordResetToken> findByUserIdAndUsedAtIsNull(Long userId);
	long countByUserIdAndRequestedAtAfter(Long userId, LocalDateTime after);
	void deleteByExpiresAtBefore(LocalDateTime when);
}
