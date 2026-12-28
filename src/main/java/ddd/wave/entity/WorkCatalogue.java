package ddd.wave.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** One row of the PMP master list: a task and subtask with how the time is classified. */
@Entity
public class WorkCatalogue {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(length = 40)
	private String source;
	private String taskName;
	private String subtaskName;
	private String classification;
	private String workState;
	private String proposedTaskName;
	private String proposedSubtaskName;
	private String billingStatus;
	private String applicableRole;
	@Column(length = 1000)
	private String guidance;
	private String decision;

	/** Typed or corrected in WAVE: loading the workbook again leaves it alone. */
	@Column(columnDefinition = "boolean default false")
	private Boolean manual;

	public boolean isManual() { return Boolean.TRUE.equals(manual); }
	public void setManual(boolean v) { manual = v; }
	public void setSource(String v) { source = v; }
	public void setTaskName(String v) { taskName = v; }
	public void setSubtaskName(String v) { subtaskName = v; }

	public WorkCatalogue() {
	}

	public WorkCatalogue(String source, String taskName, String subtaskName) {
		this.source = source;
		this.taskName = taskName;
		this.subtaskName = subtaskName;
	}

	public Long getId() { return id; }
	public String getSource() { return source; }
	public String getTaskName() { return taskName; }
	public String getSubtaskName() { return subtaskName; }
	public String getClassification() { return classification; }
	public String getWorkState() { return workState; }
	public String getProposedTaskName() { return proposedTaskName; }
	public String getProposedSubtaskName() { return proposedSubtaskName; }
	public String getBillingStatus() { return billingStatus; }
	public String getApplicableRole() { return applicableRole; }
	public String getGuidance() { return guidance; }
	public String getDecision() { return decision; }

	public void setClassification(String v) { classification = v; }
	public void setWorkState(String v) { workState = v; }
	public void setProposedTaskName(String v) { proposedTaskName = v; }
	public void setProposedSubtaskName(String v) { proposedSubtaskName = v; }
	public void setBillingStatus(String v) { billingStatus = v; }
	public void setApplicableRole(String v) { applicableRole = v; }
	public void setGuidance(String v) { guidance = v; }
	public void setDecision(String v) { decision = v; }
}
