package ddd.wave.bind;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;

import ddd.wave.entity.Productivity;

public class ProductivityForm {

	@DateTimeFormat(pattern = "yyyy-MM-dd")
	private LocalDate date = LocalDate.now(); // Default to current date
	private LocalTime startTime;
	private LocalTime endTime;
	private String breakTime;
	private int unitsCompleted;
	private String reasonLow;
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
