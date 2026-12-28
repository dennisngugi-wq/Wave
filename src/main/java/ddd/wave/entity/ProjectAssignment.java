package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** A person assigned to a whole project: they may pick any open task and subtask of it. */
@Entity
@Table(name = "project_assignment", uniqueConstraints = @UniqueConstraint(columnNames = { "project_id", "employee_id" }))
public class ProjectAssignment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "project_id", nullable = false)
	private Long projectId;

	@Column(name = "employee_id", nullable = false)
	private Long employeeId;

	private String assignedBy;
	private LocalDateTime assignedAt;

	public Long getId() { return id; }
	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long v) { this.employeeId = v; }
	public String getAssignedBy() { return assignedBy; }
	public void setAssignedBy(String v) { this.assignedBy = v; }
	public LocalDateTime getAssignedAt() { return assignedAt; }
	public void setAssignedAt(LocalDateTime v) { this.assignedAt = v; }
}
