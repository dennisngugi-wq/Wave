package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** A one-time password reset link. Only a hash of the token is stored, so a copy of the database cannot be used to reset anyone. */
@Entity
@Table(name = "password_reset_token", indexes = { @Index(columnList = "tokenHash", unique = true), @Index(columnList = "userId") })
public class PasswordResetToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(nullable = false)
	private Long userId;
	@Column(nullable = false, length = 64)
	private String tokenHash;
	@Column(nullable = false)
	private LocalDateTime requestedAt;
	@Column(nullable = false)
	private LocalDateTime expiresAt;
	private LocalDateTime usedAt;
	@Column(length = 64)
	private String requestedFrom;

	public Long getId() { return id; }
	public Long getUserId() { return userId; }
	public void setUserId(Long v) { this.userId = v; }
	public String getTokenHash() { return tokenHash; }
	public void setTokenHash(String v) { this.tokenHash = v; }
	public LocalDateTime getRequestedAt() { return requestedAt; }
	public void setRequestedAt(LocalDateTime v) { this.requestedAt = v; }
	public LocalDateTime getExpiresAt() { return expiresAt; }
	public void setExpiresAt(LocalDateTime v) { this.expiresAt = v; }
	public LocalDateTime getUsedAt() { return usedAt; }
	public void setUsedAt(LocalDateTime v) { this.usedAt = v; }
	public String getRequestedFrom() { return requestedFrom; }
	public void setRequestedFrom(String v) { this.requestedFrom = v; }
}
