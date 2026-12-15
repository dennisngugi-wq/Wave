package ddd.wave.bind;

import ddd.wave.util.SubTaskStatus;

public class ProjectForm {
	private Long id;
	private Long clientId;
	private String projectName;
	private String projectCode;
	private String description;

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}
	private Long approverId;

	public Long getApproverId() {
		return approverId;
	}

	public void setApproverId(Long approverId) {
		this.approverId = approverId;
	}
	private String office;
	private String serviceLine;
	private SubTaskStatus subTaskStatus = SubTaskStatus.OPEN;

	// Getters and setters

	public Long getClientId() {
		return clientId;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public void setClientId(Long clientId) {
		this.clientId = clientId;
	}

	public String getProjectName() {
		return projectName;
	}

	public void setProjectName(String projectName) {
		this.projectName = projectName;
	}

	public String getProjectCode() {
		return projectCode;
	}

	public void setProjectCode(String projectCode) {
		this.projectCode = projectCode;
	}

	public String getOffice() {
		return office;
	}

	public void setOffice(String office) {
		this.office = office;
	}

	public String getServiceLine() {
		return serviceLine;
	}

	public void setServiceLine(String serviceLine) {
		this.serviceLine = serviceLine;
	}

	public SubTaskStatus getSubTaskStatus() {
		return subTaskStatus;
	}

	public void setSubTaskStatus(SubTaskStatus subTaskStatus) {
		this.subTaskStatus = subTaskStatus;
	}

}
