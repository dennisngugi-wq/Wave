package ddd.wave.entity;

import java.time.LocalDateTime;

import ddd.wave.util.Office;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A new project, task or subtask waiting for (or decided by) the location admin. */
@Entity
@Table(name = "approval_request")
public class ApprovalRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	/** PROJECT, TASK or SUBTASK */
	@Column(nullable = false, length = 16)
	private String kind;

	@Column(name = "item_id", nullable = false)
	private Long itemId;

	@Column(name = "item_name", nullable = false)
	private String itemName;

	/** Where it sits, e.g. "Task Annotation in project 103605 Scandit..." */
	@Column(length = 500)
	private String context;

	@Enumerated(EnumType.STRING)
	private Office office;

	/** When it was passed up to the super admin for taking too long. */
	@Column(name = "escalated_at")
	private LocalDateTime escalatedAt;

	public LocalDateTime getEscalatedAt() { return escalatedAt; }
	public void setEscalatedAt(LocalDateTime escalatedAt) { this.escalatedAt = escalatedAt; }

	@Column(name = "requested_by", nullable = false)
	private String requestedBy;

	@Column(name = "requested_by_name")
	private String requestedByName;

	@Column(name = "requested_at", nullable = false)
	private LocalDateTime requestedAt;

	/** PENDING, APPROVED or DECLINED */
	@Column(nullable = false, length = 16)
	private String status = "PENDING";

	/** The person the creator asked to approve it. Null = the location admin of the office, as before. */
	@Column(name = "approver_id")
	private Long approverId;

	public Long getApproverId() {
		return approverId;
	}

	public void setApproverId(Long approverId) {
		this.approverId = approverId;
	}

	@Column(name = "decided_by")
	private String decidedBy;

	@Column(name = "decided_by_name")
	private String decidedByName;

	@Column(name = "decided_at")
	private LocalDateTime decidedAt;

	@Column(length = 1000)
	private String reason;

	/** Secret in the email links: lets an approver decide without signing in. */
	@Column(nullable = false, unique = true, length = 64)
	private String token;

	/** The requester has seen the decision (bell). */
	@Column(name = "requester_seen", nullable = false)
	private boolean requesterSeen;

	/** When the requester withdrew it; it is deleted 30 days later unless an admin restores it. */
	@Column(name = "withdrawn_at")
	private LocalDateTime withdrawnAt;

	public LocalDateTime getWithdrawnAt() { return withdrawnAt; }
	public void setWithdrawnAt(LocalDateTime withdrawnAt) { this.withdrawnAt = withdrawnAt; }
	public LocalDateTime getDeletesAt() { return withdrawnAt == null ? null : withdrawnAt.plusDays(ApprovalRequest.KEEP_DAYS); }
	public static final int KEEP_DAYS = 30;

	public Long getId() { return id; }
	public String getKind() { return kind; }
	public void setKind(String kind) { this.kind = kind; }
	public Long getItemId() { return itemId; }
	public void setItemId(Long itemId) { this.itemId = itemId; }
	public String getItemName() { return itemName; }
	public void setItemName(String itemName) { this.itemName = itemName; }
	public String getContext() { return context; }
	public void setContext(String context) { this.context = context; }
	public Office getOffice() { return office; }
	public void setOffice(Office office) { this.office = office; }
	public String getRequestedBy() { return requestedBy; }
	public void setRequestedBy(String requestedBy) { this.requestedBy = requestedBy; }
	public String getRequestedByName() { return requestedByName; }
	public void setRequestedByName(String requestedByName) { this.requestedByName = requestedByName; }
	public LocalDateTime getRequestedAt() { return requestedAt; }
	public void setRequestedAt(LocalDateTime requestedAt) { this.requestedAt = requestedAt; }
	public String getStatus() { return status; }
	public void setStatus(String status) { this.status = status; }
	public String getDecidedBy() { return decidedBy; }
	public void setDecidedBy(String decidedBy) { this.decidedBy = decidedBy; }
	public String getDecidedByName() { return decidedByName; }
	public void setDecidedByName(String decidedByName) { this.decidedByName = decidedByName; }
	public LocalDateTime getDecidedAt() { return decidedAt; }
	public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }
	public String getReason() { return reason; }
	public void setReason(String reason) { this.reason = reason; }
	public String getToken() { return token; }
	public void setToken(String token) { this.token = token; }
	public boolean isRequesterSeen() { return requesterSeen; }
	public void setRequesterSeen(boolean requesterSeen) { this.requesterSeen = requesterSeen; }
	public String getKindLabel() { return kind == null ? "" : kind.charAt(0) + kind.substring(1).toLowerCase(); }
}
