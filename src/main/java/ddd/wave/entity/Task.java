package ddd.wave.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ddd.wave.bind.TaskForm;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.SQLRestriction;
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
	// Live data also lists other account types on these links; load only the matching type.
	@SQLRestriction("user_type = 'ProjectManager'")
	private Set<ProjectManager> managers = new HashSet<>();

	@ManyToMany
	@JoinTable(name = "task_subtask", joinColumns = @JoinColumn(name = "task_id"), inverseJoinColumns = @JoinColumn(name = "subtask_id"))
	private Set<Subtask> subtasks = new HashSet<>();


	/** Null or APPROVED = live. PENDING = waiting for the location admin. DECLINED = turned down. */
	@jakarta.persistence.Column(name = "approval", length = 16)
	private String approval;

	/** An admin can switch a project, task or subtask off: it stays in the system but nobody can log work on it. */
	@jakarta.persistence.Column(name = "enabled", nullable = false, columnDefinition = "boolean default true")
	private boolean enabled = true;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	/** Sort order, dates and forecasts shown on the project page. All optional. */
	@Column(name = "sort_order")
	private Integer sortOrder;
	private java.time.LocalDate startDate;
	private java.time.LocalDate endDate;
	private Long volumeForecast;
	private Double hoursForecast;

	public Integer getSortOrder() { return sortOrder; }
	public void setSortOrder(Integer v) { this.sortOrder = v; }
	public java.time.LocalDate getStartDate() { return startDate; }
	public void setStartDate(java.time.LocalDate v) { this.startDate = v; }
	public java.time.LocalDate getEndDate() { return endDate; }
	public void setEndDate(java.time.LocalDate v) { this.endDate = v; }
	public Long getVolumeForecast() { return volumeForecast; }
	public void setVolumeForecast(Long v) { this.volumeForecast = v; }
	public Double getHoursForecast() { return hoursForecast; }
	public void setHoursForecast(Double v) { this.hoursForecast = v; }

	public String getApproval() {
		return approval;
	}

	public void setApproval(String approval) {
		this.approval = approval;
	}

	public boolean isPendingOrDeclined() {
		return "PENDING".equals(approval) || "DECLINED".equals(approval);
	}

	/** The office this task belongs to. Empty = the office of its project. */
	@jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
	@jakarta.persistence.Column(name = "office")
	private ddd.wave.util.Office office;

	public ddd.wave.util.Office getOffice() {
		return office;
	}

	public void setOffice(ddd.wave.util.Office office) {
		this.office = office;
	}

	/** The task's own office, or else the office of its (first) project. */
	public ddd.wave.util.Office officeOr(Project project) {
		if (office != null) return office;
		if (project != null) return project.getOffice();
		return projects.stream().map(Project::getOffice).filter(java.util.Objects::nonNull).findFirst().orElse(null);
	}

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
		taskForm.setOffice(office == null ? "" : office.name());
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


	public List<String> getSubtaskNameList() {
		return getSubtasks().stream().map(Subtask::getSubtaskName).distinct().sorted().toList();
	}

	public List<String> getEmployeeNames() {
		return getSubtasks().stream().flatMap(s -> s.getEmployees().stream()).filter(e -> !e.isArchived())
				.map(e -> e.getFullName()).distinct().sorted().toList();
	}
}
