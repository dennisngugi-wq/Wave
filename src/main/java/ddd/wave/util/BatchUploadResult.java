package ddd.wave.util;

import java.util.ArrayList;
import java.util.List;

public class BatchUploadResult {
	private List<String> errors = new ArrayList<>();
	private int projectsCreated;
	private int tasksCreated;
	private int subtasksCreated;

	public List<String> getErrors() {
		return errors;
	}

	public void setErrors(List<String> errors) {
		this.errors = errors;
	}

	public int getProjectsCreated() {
		return projectsCreated;
	}

	public void setProjectsCreated(int projectsCreated) {
		this.projectsCreated = projectsCreated;
	}

	public int getTasksCreated() {
		return tasksCreated;
	}

	public void setTasksCreated(int tasksCreated) {
		this.tasksCreated = tasksCreated;
	}

	public int getSubtasksCreated() {
		return subtasksCreated;
	}

	public void setSubtasksCreated(int subtasksCreated) {
		this.subtasksCreated = subtasksCreated;
	}

}
