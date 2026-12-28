package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "status_change")
public class StatusChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false, length = 12)
	private String kind;

	@Column(nullable = false)
	private Long targetId;

	private Long projectId;

	@Column(length = 255)
	private String targetName;

	@Column(nullable = false)
	private boolean enabled;

	@Column(length = 120)
	private String changedBy;

	@Column(nullable = false)
	private LocalDateTime changedAt;

	@Column(length = 500)
	private String reason;

	public String getKind() { return kind; }
	public void setKind(String v) { this.kind = v; }
	public Long getTargetId() { return targetId; }
	public void setTargetId(Long v) { this.targetId = v; }
	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public String getTargetName() { return targetName; }
	public void setTargetName(String v) { this.targetName = v; }
	public boolean isEnabled() { return enabled; }
	public void setEnabled(boolean v) { this.enabled = v; }
	public String getChangedBy() { return changedBy; }
	public void setChangedBy(String v) { this.changedBy = v; }
	public String getReason() { return reason; }
	public void setReason(String v) { this.reason = v; }
	public LocalDateTime getChangedAt() { return changedAt; }
	public void setChangedAt(LocalDateTime v) { this.changedAt = v; }
}
