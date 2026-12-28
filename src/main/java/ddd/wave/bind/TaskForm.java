package ddd.wave.bind;

import java.util.List;

public class TaskForm {
	private Long id;
	private String taskName;
	private Long projectId;
	private List<Long> managerIds;
	private String office;
	private List<SubtaskRow> subtasks = new java.util.ArrayList<>();

	public List<SubtaskRow> getSubtasks() {
		return subtasks;
	}

	public void setSubtasks(List<SubtaskRow> subtasks) {
		this.subtasks = subtasks;
	}

	public String getOffice() {
		return office;
	}

	public void setOffice(String office) {
		this.office = office;
	}

	// Getters and setters

	public String getTaskName() {
		return taskName;
	}

	public Long getId() {
		return id;
	}

	public void setTaskName(String taskName) {
		this.taskName = taskName;
	}

	public Long getProjectId() {
		return projectId;
	}

	public void setProjectId(Long projectId) {
		this.projectId = projectId;
	}

	public void setId(Long id) {
		this.id = id;

	}

	public List<Long> getManagerIds() {
		return managerIds;
	}

	public void setManagerIds(List<Long> managerIds) {
		this.managerIds = managerIds;
	}
}
