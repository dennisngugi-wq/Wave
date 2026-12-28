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
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
// Reports and the monthly pages filter by date, person, subtask and project; without these every page scans the whole table.
@Table(name = "productivity", indexes = {
		@Index(name = "ix_productivity_date", columnList = "date"),
		@Index(name = "ix_productivity_employee_date", columnList = "employee_id, date"),
		@Index(name = "ix_productivity_subtask_date", columnList = "subtask_id, date"),
		@Index(name = "ix_productivity_project_date", columnList = "projectId, date") })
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

	/** Breaks with their clock times, e.g. "12:00-12:30, 15:00-15:10". */
	@Column(length = 500)
	private String breaks;

	/** "AUTO" when the timer recorded the times, "MANUAL" when they were typed in. */
	@Column(length = 10)
	private String entryMode;

	/** Entered through an approved backfill request. */
	private Boolean backfill;

	public boolean isBackfill() {
		// entries approved before the flag existed carry the note in their late reason
		return Boolean.TRUE.equals(backfill) || (getLateReason() != null && getLateReason().contains("(backfill approved by"));
	}

	public void setBackfill(boolean value) {
		this.backfill = value ? true : null;
	}

	public String getBreaks() {
		return breaks;
	}

	public void setBreaks(String breaks) {
		this.breaks = breaks;
	}

	public String getEntryMode() {
		return entryMode;
	}

	public void setEntryMode(String entryMode) {
		this.entryMode = entryMode;
	}

	public String getEntryType() {
		return isBackfill() ? "Backfill" : "MANUAL".equals(entryMode) ? "Manual" : "AUTO".equals(entryMode) ? "Automatic" : "";
	}

	/** Time actually worked: the stored duration (breaks already taken off), else start to end. */
	public long workedMinutes() {
		if (duration != null) return duration.toMinutes();
		return startTime == null || endTime == null ? 0 : minutesBetween(startTime, endTime);
	}

	// Same rule as Numbered.label: the project number in front of the name.
	@Formula("(select case when p.project_code regexp '^[A-Z]{0,4}[0-9]{2,}[A-Z0-9-]*$' and p.project_name not like concat(p.project_code, '%') "
			+ "and not (substring_index(p.project_name, ' ', 1) regexp '[0-9]{2}' and p.project_code like concat(substring_index(p.project_name, ' ', 1), '%')) "
			+ "then concat(p.project_code, ' ', p.project_name) else p.project_name end from project p where p.id = project_id)") 
	private String projectName;

	public Productivity() {
	}

	/** Minutes from start to end; an end earlier than the start means it crossed midnight. */
	public static long minutesBetween(LocalTime start, LocalTime end) {
		long m = java.time.temporal.ChronoUnit.MINUTES.between(start, end);
		return m < 0 ? m + 24 * 60 : m;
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

	/** How an entry did: {@code key} for filters, {@code label} to show, {@code tone} for the pill colour, {@code hint} on hover. */
	public record Result(String key, String label, String tone, String hint) {
	}

	/**
	 * The result of this entry. Work with a target is judged by units per hour against it; leave, downtime and
	 * hours-only work is recorded time with nothing to measure, so it says what it is instead.
	 */
	@jakarta.persistence.Transient
	@com.fasterxml.jackson.annotation.JsonIgnore
	public Result getResult() {
		Subtask s = subtask;
		if (s == null) return new Result("", "-", "", "");
		if (ddd.wave.config.CompanyActivity.isLeave(s.getSubtaskName()))
			return new Result("leave", "Leave", "info", "Time away from work: recorded, not measured against a target");
		boolean downtime = !s.getTasks().isEmpty() && s.getTasks().stream().allMatch(t -> ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName()));
		if (downtime)
			return new Result("downtime", "Downtime", "", "Meetings, training, breaks or tool issues: recorded time, no output expected");
		if (s.getUnitType() == ddd.wave.util.UnitType.HOURS && getUnitsCompleted() <= 0)
			return new Result("time", "Time recorded", "", "This subtask is counted in hours only, so there is no units target");
		int target = s.getTargetProductivity();
		if (target <= 0) return new Result("notarget", "No target set", "", "Units were recorded but this subtask has no target yet");
		if (getHoursWorked() <= 0) return new Result("", "-", "", "");
		double rate = getUnitsPerHour();
		int pct = (int) Math.round(rate * 100 / target);
		String of = pct + "% of the target of " + target + " an hour";
		if (s.getUpperBoundProductivity() > target && rate > s.getUpperBoundProductivity())
			return new Result("high", "Check entry", "warn", "Above the realistic limit of " + s.getUpperBoundProductivity() + " an hour: please check the units and times");
		if (pct >= 120) return new Result("exceeded", "Exceeded target", "good", of);
		if (pct >= 100) return new Result("met", "Met target", "good", of);
		if (pct >= 80) return new Result("close", "Close to target", "warn", of);
		return new Result("below", "Below target", "bad", of);
	}

	public double getUnitsPerHour() {
		double hours = getHoursWorked();
		return hours > 0 ? unitsCompleted / hours : 0.0;
	}

	public String getProjectName() {
		return projectName;
	}

	private Integer typingPracticeMinutes;

	/** Set for the after-midnight part of a shift; other night entries are recognised by their times. */
	private Boolean nightShift;

	public void setNightShift(Boolean nightShift) { this.nightShift = nightShift; }

	public boolean isNightShift() {
		return Boolean.TRUE.equals(nightShift) || (startTime != null && endTime != null && endTime.isBefore(startTime));
	}

	/** The break times when known, otherwise the total break as "HH:mm total"; "" when there was none. */
	public String getBreaksShown() {
		if (breaks != null && !breaks.isBlank()) return breaks;
		if (startTime == null || endTime == null || "Break Time".equals(subtask == null ? null : subtask.getSubtaskName())) return "";
		long off = minutesBetween(startTime, endTime) - workedMinutes();
		return off <= 0 ? "" : String.format("%02d:%02d total", off / 60, off % 60);
	}

	public Integer getTypingPracticeMinutes() { return typingPracticeMinutes; }
	public void setTypingPracticeMinutes(Integer typingPracticeMinutes) { this.typingPracticeMinutes = typingPracticeMinutes; }

	/** "HH:mm", or "" when none was recorded. */
	public String getTypingPracticeText() {
		return typingPracticeMinutes == null || typingPracticeMinutes == 0 ? ""
				: String.format("%02d:%02d", typingPracticeMinutes / 60, typingPracticeMinutes % 60);
	}

	/** When the entry was saved; null for entries made before this was recorded. */
	@Column
	private java.time.LocalDateTime recordedAt;

	/** Why a past day was entered late (required for late entries). */
	@Column(length = 300)
	private String lateReason;

	public java.time.LocalDateTime getRecordedAt() { return recordedAt; }
	public void setRecordedAt(java.time.LocalDateTime recordedAt) { this.recordedAt = recordedAt; }
	public String getLateReason() { return lateReason; }
	public void setLateReason(String lateReason) { this.lateReason = lateReason; }

	/**
	 * Entered after its working day was over: saved on a later day than the work itself. A shift that runs past
	 * midnight may be saved the next morning without being late.
	 */
	public boolean isLate() {
		if (recordedAt == null || date == null) return false;
		return recordedAt.toLocalDate().isAfter(isNightShift() ? date.plusDays(1) : date);
	}

	/** Days between the work and the day it was entered, for "Late" labels. */
	public long getDaysLate() {
		return isLate() ? java.time.temporal.ChronoUnit.DAYS.between(date, recordedAt.toLocalDate()) : 0;
	}
}