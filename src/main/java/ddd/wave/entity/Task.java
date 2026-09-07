package ddd.wave.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ddd.wave.bind.TaskForm;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;

@Entity
public class Task {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String taskName;
	
	@ManyToMany(mappedBy = "tasks")
	private Set<Project> projects = new HashSet<>();

	@ManyToMany(mappedBy = "tasks")
	private Set<ProjectManager> managers = new HashSet<>();

	@ManyToMany
	@JoinTable(name = "task_subtask", joinColumns = @JoinColumn(name = "task_id"), inverseJoinColumns = @JoinColumn(name = "subtask_id"))
	private Set<Subtask> subtasks = new HashSet<>();

	// Constructors
	public Task() {
	}

	public Task(String taskName, Set<Project> projects) {
		this.taskName = taskName;
		this.projects = projects;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getTaskName() {
		return taskName;
	}

	public void setTaskName(String taskName) {
		this.taskName = taskName;
	}

	public Set<Project> getProjects() {
		return projects;
	}

	public void setProjects(Set<Project> projects) {
		this.projects = projects;
	}

	public Set<Subtask> getSubtasks() {
		return subtasks;
	}

	public void setSubtasks(Set<Subtask> subtasks) {
		this.subtasks = subtasks;
	}

	public Set<ProjectManager> getManagers() {
		return managers;
	}

	public void setManagers(Set<ProjectManager> managers) {
		this.managers = managers;
	}

	public TaskForm toTaskForm() {

		TaskForm taskForm = new TaskForm();
		taskForm.setId(id);

		List<Long> projectIds = new ArrayList<>();

		for (Project project : projects) {
			projectIds.add(project.getId());
		}

		// while a task can be attached to many projects, for starting we will work with
		// tasks only being attached to one project

		if (projectIds != null && !projectIds.isEmpty()) {
			taskForm.setProjectId(projectIds.get(0));
		} else {
			taskForm.setProjectId(null); // or a default value
		}

		taskForm.setTaskName(taskName);

		List<Long> managerIds = new ArrayList<>();
		for (ProjectManager manager : managers) {
			managerIds.add(manager.getId());
		}
		taskForm.setManagerIds(managerIds);

		return taskForm;
	}

	public List<String> getProjectNames() {

		Set<String> projectNames = new HashSet<>();

		for (Project proj : projects) {

			projectNames.add(proj.getProjectName());
		}

		return new ArrayList<>(projectNames);
	}

	public List<String> getOfficeNames() {

		Set<String> officeNames = new HashSet<>();

		for (Project proj : projects) {

			officeNames.add(proj.getOffice().toString());
		}

		return new ArrayList<>(officeNames);
	}

	public void addProject(Project project) {
		if (projects.add(project)) {
			project.getTasks().add(this);
		}
	}

	public void removeProject(Project project) {
		if (projects.remove(project)) {
			project.getTasks().remove(this);
		}
	}

	public void addSubtask(Subtask subtask) {
		if (subtasks.add(subtask)) {
			subtask.getTasks().add(this);
		}
	}

	public void removeSubtask(Subtask subtask) {
		if (subtasks.remove(subtask)) {
			subtask.getTasks().remove(this);
		}
	}

	public void addManager(ProjectManager manager) {
		if (manager != null && managers.add(manager)) {
			manager.getTasks().add(this);
		}
	}

}
