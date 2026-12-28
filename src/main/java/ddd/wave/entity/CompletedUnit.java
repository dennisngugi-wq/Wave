package ddd.wave.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "completed_unit")
public class CompletedUnit {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	public Long getId() { return id; }

	@Column(nullable = false)
	private Long projectId;

	@Column(nullable = false)
	private Long taskId;

	@Column(nullable = false)
	private LocalDate day;

	private long units;

	@Column(length = 300)
	private String note;

	@Column(length = 120)
	private String addedBy;

	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public Long getTaskId() { return taskId; }
	public void setTaskId(Long v) { this.taskId = v; }
	public LocalDate getDay() { return day; }
	public void setDay(LocalDate v) { this.day = v; }
	public long getUnits() { return units; }
	public void setUnits(long v) { this.units = v; }
	public String getNote() { return note; }
	public void setNote(String v) { this.note = v; }
	public String getAddedBy() { return addedBy; }
	public void setAddedBy(String v) { this.addedBy = v; }
}
