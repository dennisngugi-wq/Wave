package ddd.wave.bind;

import java.util.List;

import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

public class SubtaskForm {

	private Long id;
	private String subtaskName;
	private Long taskId;
	private List<Long> supervisorIds;
	private UnitType unitType;
	private SubTaskStatus subTaskStatus = SubTaskStatus.OPEN;
	private int targetProductivity;
	private int upperBoundProductivity;

	private boolean targetsManaged;
	private String targetLevel = "Not Managed";
	private String office = "";

	public String getOffice() {
		return office;
	}

	public void setOffice(String office) {
		this.office = office;
	}

	// Getters and Setters

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getSubtaskName() {
		return subtaskName;
	}

	public void setSubtaskName(String subtaskName) {
		this.subtaskName = subtaskName;
	}

	public Long getTaskId() {
		return taskId;
	}

	public void setTaskId(Long taskId) {
		this.taskId = taskId;
	}

	public List<Long> getSupervisorIds() {
		return supervisorIds;
	}

	public void setSupervisorIds(List<Long> supervisorIds) {
		this.supervisorIds = supervisorIds;
	}

	public UnitType getUnitType() {
		return unitType;
	}

	public void setUnitType(UnitType unitType) {
		this.unitType = unitType;
	}

	public SubTaskStatus getSubTaskStatus() {
		return subTaskStatus;
	}

	public void setSubTaskStatus(SubTaskStatus subTaskStatus) {
		this.subTaskStatus = subTaskStatus;
	}

	public int getTargetProductivity() {
		return targetProductivity;
	}

	public void setTargetProductivity(int targetProductivity) {
		this.targetProductivity = targetProductivity;
	}

	public int getUpperBoundProductivity() {
		return upperBoundProductivity;
	}

	public void setUpperBoundProductivity(int upperBoundProductivity) {
		this.upperBoundProductivity = upperBoundProductivity;
	}

	public boolean isTargetsManaged() {
		return targetsManaged;
	}

	public void setTargetsManaged(boolean isTargetsManaged) {
		this.targetsManaged = isTargetsManaged;
	}

	public String getTargetLevel() {
		return targetLevel;
	}

	public void setTargetLevel(String targetLevel) {
		this.targetLevel = targetLevel;
	}
}