package ddd.wave.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A timer that is running right now: one row per employee, removed when the day is ended or saved. */
@Entity
public class LiveSession {

	@Id
	private Long employeeId;
	private Long projectId;
	private Long subtaskId;
	private long startedAt; // epoch milliseconds, so each viewer sees it in their own time zone
	private Long breakSince; // null while working
	private long lastSeen;
	private Long taskId;
	/** Finished breaks as "fromMs-toMs,...", so the timer can be rebuilt on another browser. */
	@jakarta.persistence.Column(length = 2000)
	private String breaks;

	private Boolean lunch; // true while the current break is lunch

	public boolean isLunch() { return Boolean.TRUE.equals(lunch); }
	public void setLunch(Boolean lunch) { this.lunch = lunch; }
	public Long getTaskId() { return taskId; }
	public void setTaskId(Long taskId) { this.taskId = taskId; }
	public String getBreaks() { return breaks; }
	public void setBreaks(String breaks) { this.breaks = breaks; }

	public Long getEmployeeId() { return employeeId; }
	public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
	public Long getProjectId() { return projectId; }
	public void setProjectId(Long projectId) { this.projectId = projectId; }
	public Long getSubtaskId() { return subtaskId; }
	public void setSubtaskId(Long subtaskId) { this.subtaskId = subtaskId; }
	public long getStartedAt() { return startedAt; }
	public void setStartedAt(long startedAt) { this.startedAt = startedAt; }
	public Long getBreakSince() { return breakSince; }
	public void setBreakSince(Long breakSince) { this.breakSince = breakSince; }
	public long getLastSeen() { return lastSeen; }
	public void setLastSeen(long lastSeen) { this.lastSeen = lastSeen; }
}
