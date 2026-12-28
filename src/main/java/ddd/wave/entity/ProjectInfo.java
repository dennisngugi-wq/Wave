package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project_info")
public class ProjectInfo {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false, unique = true)
	private Long projectId;

	private LocalDate startDate;

	private LocalDate endDate;

	@Column(length = 120)
	private String createdBy;

	private LocalDateTime createdAt;

	@Column(columnDefinition = "text")
	private String wiki;

	@Column(length = 40)
	private String pricingModel;

	@Column(precision = 14, scale = 4)
	private BigDecimal ratePerUnit;

	@Column(precision = 14, scale = 4)
	private BigDecimal ratePerHour;

	@Column(length = 8)
	private String currency;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public LocalDate getStartDate() { return startDate; }
	public void setStartDate(LocalDate v) { this.startDate = v; }
	public LocalDate getEndDate() { return endDate; }
	public void setEndDate(LocalDate v) { this.endDate = v; }
	public String getCreatedBy() { return createdBy; }
	public void setCreatedBy(String v) { this.createdBy = v; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime v) { this.createdAt = v; }
	public String getWiki() { return wiki; }
	public void setWiki(String v) { this.wiki = v; }
	public String getPricingModel() { return pricingModel; }
	public void setPricingModel(String v) { this.pricingModel = v; }
	public BigDecimal getRatePerUnit() { return ratePerUnit; }
	public void setRatePerUnit(BigDecimal v) { this.ratePerUnit = v; }
	public BigDecimal getRatePerHour() { return ratePerHour; }
	public void setRatePerHour(BigDecimal v) { this.ratePerHour = v; }
	public String getCurrency() { return currency; }
	public void setCurrency(String v) { this.currency = v; }
}
