package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "project_forecast")
public class ProjectForecast {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false)
	private Long projectId;

	@Column(nullable = false)
	private LocalDate month;

	@Column(precision = 14, scale = 2)
	private BigDecimal hours;

	@Column(precision = 16, scale = 2)
	private BigDecimal volume;

	@Column(precision = 16, scale = 2)
	private BigDecimal revenue;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public LocalDate getMonth() { return month; }
	public void setMonth(LocalDate v) { this.month = v; }
	public BigDecimal getHours() { return hours; }
	public void setHours(BigDecimal v) { this.hours = v; }
	public BigDecimal getVolume() { return volume; }
	public void setVolume(BigDecimal v) { this.volume = v; }
	public BigDecimal getRevenue() { return revenue; }
	public void setRevenue(BigDecimal v) { this.revenue = v; }
}
