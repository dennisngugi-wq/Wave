package ddd.wave.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Add Team Entry, lent by a super admin to an admin or supervisor until a set time. */
@Entity
@Table(name = "team_entry_right")
public class TeamEntryRight {

	@Id
	private Long userId;
	private Instant expiresAt;
	private String grantedBy;
	private Instant grantedAt;

	public Long getUserId() { return userId; }
	public void setUserId(Long userId) { this.userId = userId; }
	public Instant getExpiresAt() { return expiresAt; }
	public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
	public String getGrantedBy() { return grantedBy; }
	public void setGrantedBy(String grantedBy) { this.grantedBy = grantedBy; }
	public Instant getGrantedAt() { return grantedAt; }
	public void setGrantedAt(Instant grantedAt) { this.grantedAt = grantedAt; }
}
