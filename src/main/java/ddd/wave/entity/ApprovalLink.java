package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One approver's secret link in an approval email: who may decide, without signing in. */
@Entity
@Table(name = "approval_link")
public class ApprovalLink {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "request_id", nullable = false)
	private Long requestId;
	@Column(name = "user_id", nullable = false)
	private Long userId;
	@Column(nullable = false, unique = true, length = 64)
	private String token;
	@Column(name = "expires_at", nullable = false)
	private LocalDateTime expiresAt;

	public ApprovalLink() {
	}

	public ApprovalLink(Long requestId, Long userId, String token, LocalDateTime expiresAt) {
		this.requestId = requestId;
		this.userId = userId;
		this.token = token;
		this.expiresAt = expiresAt;
	}

	public Long getRequestId() { return requestId; }
	public Long getUserId() { return userId; }
	public String getToken() { return token; }
	public LocalDateTime getExpiresAt() { return expiresAt; }
}
