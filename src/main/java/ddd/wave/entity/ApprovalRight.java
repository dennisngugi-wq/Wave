package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** What an admin has let a manager or supervisor approve, on top of what admins approve. */
@Entity
@Table(name = "approval_right")
public class ApprovalRight {

	@Id
	private Long userId;
	/** New clients, projects, tasks and subtasks. */
	private boolean work;
	/** Backfill and leave requests. */
	private boolean people;
	private String grantedBy;
	private LocalDateTime grantedAt;

	public Long getUserId() { return userId; }
	public void setUserId(Long userId) { this.userId = userId; }
	public boolean isWork() { return work; }
	public void setWork(boolean work) { this.work = work; }
	public boolean isPeople() { return people; }
	public void setPeople(boolean people) { this.people = people; }
	public String getGrantedBy() { return grantedBy; }
	public void setGrantedBy(String grantedBy) { this.grantedBy = grantedBy; }
	public LocalDateTime getGrantedAt() { return grantedAt; }
	public void setGrantedAt(LocalDateTime grantedAt) { this.grantedAt = grantedAt; }
}
