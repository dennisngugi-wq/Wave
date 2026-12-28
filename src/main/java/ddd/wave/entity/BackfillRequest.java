package ddd.wave.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Work or leave entered for a day that is more than two days past. It only counts once a supervisor (or the project
 * manager, or an admin) approves it; until then nothing is recorded in the logs.
 */
@Entity
@Table(name = "backfill_request")
public class BackfillRequest {

	public static final String WORK = "WORK", LEAVE = "LEAVE", PENDING = "PENDING", APPROVED = "APPROVED", DECLINED = "DECLINED";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long employeeId;
	@Column(nullable = false, length = 8)
	private String kind;
	@Column(nullable = false, length = 10)
	private String status = PENDING;

	/** The day worked, or the first day of the leave. */
	@Column(nullable = false)
	private LocalDate forDate;
	private int days = 1;
	@Column(length = 40)
	private String leaveType;

	private Long projectId;
	private Long taskId;
	private Long subtaskId;
	private LocalTime startTime;
	private LocalTime endTime;
	private int breakMinutes;
	private int unitsCompleted;
	private boolean nightShift;
	@Column(length = 500)
	private String notes;
	/** Why it was not entered on the day. */
	@Column(length = 300)
	private String reason;

	private LocalDateTime requestedAt;
	private String decidedBy;
	private LocalDateTime decidedAt;
	@Column(length = 300)
	private String decisionNote;

	public Long getId() { return id; }
	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long v) { this.employeeId = v; }
	public String getKind() { return kind; }
	public void setKind(String v) { this.kind = v; }
	public String getStatus() { return status; }
	public void setStatus(String v) { this.status = v; }
	public LocalDate getForDate() { return forDate; }
	public void setForDate(LocalDate v) { this.forDate = v; }
	public int getDays() { return days; }
	public void setDays(int v) { this.days = v; }
	public String getLeaveType() { return leaveType; }
	public void setLeaveType(String v) { this.leaveType = v; }
	public Long getProjectId() { return projectId; }
	public void setProjectId(Long v) { this.projectId = v; }
	public Long getTaskId() { return taskId; }
	public void setTaskId(Long v) { this.taskId = v; }
	public Long getSubtaskId() { return subtaskId; }
	public void setSubtaskId(Long v) { this.subtaskId = v; }
	public LocalTime getStartTime() { return startTime; }
	public void setStartTime(LocalTime v) { this.startTime = v; }
	public LocalTime getEndTime() { return endTime; }
	public void setEndTime(LocalTime v) { this.endTime = v; }
	public int getBreakMinutes() { return breakMinutes; }
	public void setBreakMinutes(int v) { this.breakMinutes = v; }
	public int getUnitsCompleted() { return unitsCompleted; }
	public void setUnitsCompleted(int v) { this.unitsCompleted = v; }
	public boolean isNightShift() { return nightShift; }
	public void setNightShift(boolean v) { this.nightShift = v; }
	public String getNotes() { return notes; }
	public void setNotes(String v) { this.notes = v; }
	public String getReason() { return reason; }
	public void setReason(String v) { this.reason = v; }
	public LocalDateTime getRequestedAt() { return requestedAt; }
	public void setRequestedAt(LocalDateTime v) { this.requestedAt = v; }
	public String getDecidedBy() { return decidedBy; }
	public void setDecidedBy(String v) { this.decidedBy = v; }
	public LocalDateTime getDecidedAt() { return decidedAt; }
	public void setDecidedAt(LocalDateTime v) { this.decidedAt = v; }
	public String getDecisionNote() { return decisionNote; }
	public void setDecisionNote(String v) { this.decisionNote = v; }
}
