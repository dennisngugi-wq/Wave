package ddd.wave.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** The AC and QA scores a project manager or supervisor gives one person for one project in one month. */
@Entity
@Table(name = "performance_score", uniqueConstraints = @UniqueConstraint(columnNames = { "employeeId", "projectId", "scoreMonth" }))
public class PerformanceScore {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	@Column(nullable = false)
	private Long employeeId;
	@Column(nullable = false)
	private Long projectId;
	@Column(nullable = false, length = 7)
	private String scoreMonth; // yyyy-MM
	private Integer acScore;
	private Integer qaScore;
	@Column(length = 300)
	private String comment;
	private String scoredBy;
	private LocalDateTime scoredAt;

	public Long getId() { return id; }
	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long v) { this.employeeId = v; }
	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public String getScoreMonth() { return scoreMonth; }
	public void setScoreMonth(String v) { this.scoreMonth = v; }
	public Integer getAcScore() { return acScore; }
	public void setAcScore(Integer v) { this.acScore = v; }
	public Integer getQaScore() { return qaScore; }
	public void setQaScore(Integer v) { this.qaScore = v; }
	public String getComment() { return comment; }
	public void setComment(String v) { this.comment = v; }
	public String getScoredBy() { return scoredBy; }
	public void setScoredBy(String v) { this.scoredBy = v; }
	public LocalDateTime getScoredAt() { return scoredAt; }
	public void setScoredAt(LocalDateTime v) { this.scoredAt = v; }
}
