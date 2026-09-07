package ddd.wave.entity;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

import org.hibernate.annotations.Formula;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
public class Productivity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne
	@JoinColumn(name = "employee_id", nullable = false)
	private Employee employee;

	@Column(nullable = false)
	private LocalDate date; // Which day

	@Column
	private String notes = "";

	@ManyToOne
	@JoinColumn(name = "subtask_id", nullable = false) // Ensure subtask is required
	private Subtask subtask;

	@Column(nullable = false)
	private LocalTime startTime;

	@Column(nullable = false)
	private LocalTime endTime;

	@Column(nullable = false)
	private Duration duration;

	@Column(nullable = false)
	private int unitsCompleted;

	@Column(nullable = false)
	private Long projectId;

	@Column(nullable = false)
	private Long affectedTaskId;

	@Column(nullable = false)
	private Long affectedSubtaskId;

	@Formula("(select p.project_name from project p where p.id = project_id)") 
	private String projectName;

	public Productivity() {
	}

	public Productivity(Employee employee, LocalDate date) {
		this.employee = employee;
		this.date = date;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Employee getEmployee() {
		return employee;
	}

	public void setEmployee(Employee employee) {
		this.employee = employee;
	}

	public LocalDate getDate() {
		return date;
	}

	public void setDate(LocalDate date) {
		this.date = date;
	}

	public String getNotes() {
		return notes;
	}

	public void setNotes(String notes) {
		this.notes = notes;
	}

	public Subtask getSubtask() {
		return subtask;
	}

	public void setSubtask(Subtask subtask) {
		this.subtask = subtask;
	}

	public LocalTime getStartTime() {
		return startTime;
	}

	public void setStartTime(LocalTime startTime) {
		this.startTime = startTime;
	}

	public LocalTime getEndTime() {
		return endTime;
	}

	public void setEndTime(LocalTime endTime) {
		this.endTime = endTime;
	}

	public int getUnitsCompleted() {
		return unitsCompleted;
	}

	public void setUnitsCompleted(int unitsCompleted) {
		this.unitsCompleted = unitsCompleted;
	}

	public Long getAffectedTaskId() {
		return affectedTaskId;
	}

	public void setAffectedTaskId(Long affectedTaskId) {
		this.affectedTaskId = affectedTaskId;
	}

	public Long getAffectedSubtaskId() {
		return affectedSubtaskId;
	}

	public void setAffectedSubtaskId(Long affectedSubtaskId) {
		this.affectedSubtaskId = affectedSubtaskId;
	}

	public Long getProjectId() {
		return projectId;
	}

	public void setProjectId(Long projectId) {
		this.projectId = projectId;
	}

	public Duration getDuration() {
		return duration;
	}

	public void setDuration(Duration duration) {
		this.duration = duration;
	}

	public String getFormattedDuration() {
		if (duration == null)
			return "";
		long hours = duration.toHours();
		long minutes = duration.toMinutes() % 60;
		return String.format("%02d:%02d", hours, minutes);
	}

	public double getHoursWorked() {
		if (duration == null || duration.isZero())
			return 0.0;
		return duration.toMinutes() / 60.0;
	}

	public double getUnitsPerHour() {
		double hours = getHoursWorked();
		return hours > 0 ? unitsCompleted / hours : 0.0;
	}

	public String getProjectName() {
		return projectName;
	}
}