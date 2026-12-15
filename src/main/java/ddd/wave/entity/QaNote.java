package ddd.wave.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A follow-up on someone whose performance on a subtask was below the average or the target. */
@Entity
@Table(name = "qa_note")
public class QaNote {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(name = "employee_id", nullable = false) private Long employeeId;
	@Column(name = "employee_name") private String employeeName;
	@Column(name = "subtask_id", nullable = false) private Long subtaskId;
	@Column(name = "subtask_name") private String subtaskName;
	@Column(name = "period_from") private LocalDate periodFrom;
	@Column(name = "period_to") private LocalDate periodTo;
	@Column(name = "per_hour") private Double perHour;
	@Column(name = "average_per_hour") private Double averagePerHour;
	@Column(name = "target") private Integer target;
	@Column(nullable = false, length = 60) private String action;
	@Column(length = 2000) private String comment;
	@Column(name = "author", nullable = false) private String author;
	@Column(name = "author_name") private String authorName;
	@Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
	@Column(nullable = false, length = 12) private String status = "OPEN";
	@Column(name = "resolved_by_name") private String resolvedByName;
	@Column(name = "resolved_at") private LocalDateTime resolvedAt;
	@Column(name = "employee_told", nullable = false) private boolean employeeTold;

	public Long getId() { return id; }
	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long v) { employeeId = v; }
	public String getEmployeeName() { return employeeName; }
	public void setEmployeeName(String v) { employeeName = v; }
	public Long getSubtaskId() { return subtaskId; }
	public void setSubtaskId(Long v) { subtaskId = v; }
	public String getSubtaskName() { return subtaskName; }
	public void setSubtaskName(String v) { subtaskName = v; }
	public LocalDate getPeriodFrom() { return periodFrom; }
	public void setPeriodFrom(LocalDate v) { periodFrom = v; }
	public LocalDate getPeriodTo() { return periodTo; }
	public void setPeriodTo(LocalDate v) { periodTo = v; }
	public Double getPerHour() { return perHour; }
	public void setPerHour(Double v) { perHour = v; }
	public Double getAveragePerHour() { return averagePerHour; }
	public void setAveragePerHour(Double v) { averagePerHour = v; }
	public Integer getTarget() { return target; }
	public void setTarget(Integer v) { target = v; }
	public String getAction() { return action; }
	public void setAction(String v) { action = v; }
	public String getComment() { return comment; }
	public void setComment(String v) { comment = v; }
	public String getAuthor() { return author; }
	public void setAuthor(String v) { author = v; }
	public String getAuthorName() { return authorName; }
	public void setAuthorName(String v) { authorName = v; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime v) { createdAt = v; }
	public String getStatus() { return status; }
	public void setStatus(String v) { status = v; }
	public String getResolvedByName() { return resolvedByName; }
	public void setResolvedByName(String v) { resolvedByName = v; }
	public LocalDateTime getResolvedAt() { return resolvedAt; }
	public void setResolvedAt(LocalDateTime v) { resolvedAt = v; }
	public boolean isEmployeeTold() { return employeeTold; }
	public void setEmployeeTold(boolean v) { employeeTold = v; }
}
