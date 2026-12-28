package ddd.wave.bind;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;

import ddd.wave.entity.Productivity;

public class ProductivityForm {

	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private LocalDate date = LocalDate.now(); // Default to current date
	@DateTimeFormat(pattern = "HH:mm") // what <input type="time"> needs
	private LocalTime startTime;
	@DateTimeFormat(pattern = "HH:mm") // what <input type="time"> needs
	private LocalTime endTime;
	private String breakTime;
	private String breaks; // "12:00-12:30,15:00-15:10"
	private String entryMode = "AUTO";
	private Integer leaveDays; // only for leave: number of working days away
	private String leaveType; // only for leave: one of CompanyActivity.LEAVE_TYPES

	public String getLeaveType() {
		return leaveType;
	}

	public void setLeaveType(String leaveType) {
		this.leaveType = leaveType;
	}

	public Integer getLeaveDays() {
		return leaveDays;
	}

	public void setLeaveDays(Integer leaveDays) {
		this.leaveDays = leaveDays;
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
	private boolean nightShift; // "Shift ends the next day": the date given is the end date
	private boolean continuesPrev; // after-midnight part, counted under the day the shift started
	private boolean sameShift; // the timer's "Night shift" box: the same, for timed entries
	private String typingPractice; // HH:mm

	public boolean isNightShift() { return nightShift; }
	public void setNightShift(boolean nightShift) { this.nightShift = nightShift; }
	public boolean isSameShift() { return sameShift; }
	public void setSameShift(boolean sameShift) { this.sameShift = sameShift; }
	public boolean isContinuesPrev() { return continuesPrev; }
	public void setContinuesPrev(boolean continuesPrev) { this.continuesPrev = continuesPrev; }
	public String getTypingPractice() { return typingPractice; }
	public void setTypingPractice(String typingPractice) { this.typingPractice = typingPractice; }

	private int unitsCompleted;
	private String reasonLow;
	private String lateReason; // required when a past day is entered

	public String getLateReason() { return lateReason; }
	public void setLateReason(String lateReason) { this.lateReason = lateReason; }
	private Long selectedSubtaskId;
	private Long employeeId;
	private Long selectedProjectId;
	private Long selectedTaskId;
	private Long affectedTaskId=-1L;
	private Long affectedSubtaskId = -1L;

	public LocalDate getDate() {
		return date;
	}

	public void setDate(LocalDate date) {
		this.date = date;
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

	public String getReasonLow() {
		return reasonLow;
	}

	public void setReasonLow(String reasonLow) {
		this.reasonLow = reasonLow;
	}

	public Long getSelectedSubtaskId() {
		return selectedSubtaskId;
	}

	public void setSelectedSubtaskId(Long selectedSubtaskId) {
		this.selectedSubtaskId = selectedSubtaskId;
	}

	public Long getEmployeeId() {
		return employeeId;
	}

	public void setEmployeeId(Long employeeId) {
		this.employeeId = employeeId;
	}

	public String getBreakTime() {
		return breakTime;
	}

	public void setBreakTime(String breakTime) {
		this.breakTime = breakTime;
	}

	public Long getSelectedProjectId() {
		return selectedProjectId;
	}

	public void setSelectedProjectId(Long selectedProjectId) {
		this.selectedProjectId = selectedProjectId;
	}

	public Long getSelectedTaskId() {
		return selectedTaskId;
	}

	public void setSelectedTaskId(Long selectedTaskId) {
		this.selectedTaskId = selectedTaskId;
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
	
}
