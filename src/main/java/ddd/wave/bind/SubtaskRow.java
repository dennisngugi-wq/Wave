package ddd.wave.bind;

import java.util.ArrayList;
import java.util.List;

import ddd.wave.util.UnitType;

/** One subtask set up together with its task on the "Set up a task" form. */
public class SubtaskRow {
	private String subtaskName;
	private UnitType unitType;
	private Integer targetProductivity = 0;
	private Integer upperBoundProductivity = 0;
	private List<Long> supervisorIds = new ArrayList<>();

	public String getSubtaskName() { return subtaskName; }
	public void setSubtaskName(String v) { this.subtaskName = v; }
	public UnitType getUnitType() { return unitType; }
	public void setUnitType(UnitType v) { this.unitType = v; }
	public Integer getTargetProductivity() { return targetProductivity; }
	public void setTargetProductivity(Integer v) { this.targetProductivity = v; }
	public Integer getUpperBoundProductivity() { return upperBoundProductivity; }
	public void setUpperBoundProductivity(Integer v) { this.upperBoundProductivity = v; }
	public List<Long> getSupervisorIds() { return supervisorIds; }
	public void setSupervisorIds(List<Long> v) { this.supervisorIds = v; }
}
