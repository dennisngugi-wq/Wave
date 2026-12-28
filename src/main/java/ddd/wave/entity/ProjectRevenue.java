package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project_revenue")
public class ProjectRevenue {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false)
	private Long projectId;

	@Column(nullable = false, length = 12)
	private String kind;

	@Column(length = 200)
	private String label;

	@Column(nullable = false)
	private LocalDate month;

	@Column(nullable = false, precision = 16, scale = 2)
	private BigDecimal amount;

	@Column(length = 120)
	private String addedBy;

	private LocalDateTime addedAt;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public String getKind() { return kind; }
	public void setKind(String v) { this.kind = v; }
	public String getLabel() { return label; }
	public void setLabel(String v) { this.label = v; }
	public LocalDate getMonth() { return month; }
	public void setMonth(LocalDate v) { this.month = v; }
	public BigDecimal getAmount() { return amount; }
	public void setAmount(BigDecimal v) { this.amount = v; }
	public String getAddedBy() { return addedBy; }
	public void setAddedBy(String v) { this.addedBy = v; }
	public LocalDateTime getAddedAt() { return addedAt; }
	public void setAddedAt(LocalDateTime v) { this.addedAt = v; }
}
