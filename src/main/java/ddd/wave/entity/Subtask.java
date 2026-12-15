package ddd.wave.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import ddd.wave.bind.SubtaskForm;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import org.hibernate.annotations.SQLRestriction;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;

@Entity
public class Subtask {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String subtaskName;

	@ManyToMany(mappedBy = "subtasks")
	private Set<Task> tasks = new HashSet<>();

	@ManyToMany
	@JoinTable(name = "subtask_employee", joinColumns = @JoinColumn(name = "subtask_id"), inverseJoinColumns = @JoinColumn(name = "employee_id"))
	// Live data also lists other account types on these links; load only the matching type.
	@SQLRestriction("user_type = 'Employee'")
	private List<Employee> employees = new ArrayList<>();

	@ManyToMany(mappedBy = "subtasks")
	@SQLRestriction("user_type = 'Supervisor'")
	private Set<Supervisor> supervisors = new HashSet<>();

	@OneToMany(mappedBy = "subtask")
	private List<Productivity> productivities;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private UnitType unitType;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private SubTaskStatus subTaskStatus = SubTaskStatus.OPEN;

	@Column(nullable = false)
	private int targetProductivity;

	@Column(nullable = false)
	private int upperBoundProductivity;

	@Column
	private String targetLevel = "Not Managed"; // e.g. VERY_HIGH, HIGH

	@Column(nullable = false)
	private boolean isTargetsManaged = false;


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

	/** The office this subtask belongs to; empty = the office of its task. */
	@jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
	@jakarta.persistence.Column(name = "office", length = 16)
	private ddd.wave.util.Office office;

	public ddd.wave.util.Office getOffice() {
		return office;
	}

	public void setOffice(ddd.wave.util.Office office) {
		this.office = office;
	}

	public String getApproval() {
		return approval;
	}

	public void setApproval(String approval) {
		this.approval = approval;
	}

	public boolean isPendingOrDeclined() {
		return "PENDING".equals(approval) || "DECLINED".equals(approval);
	}

	// Constructors
	public Subtask() {
	}

	public Subtask(String subtaskName, Set<Task> tasks) {
		this.subtaskName = subtaskName;
		this.tasks = tasks;
	}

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

	public Set<Task> getTasks() {
		return tasks;
	}

	public void setTasks(Set<Task> tasks) {
		this.tasks = tasks;
	}

	public List<Employee> getEmployees() {
		return employees;
	}

	public void setEmployees(List<Employee> employees) {
		this.employees = employees;
	}

	public Set<Supervisor> getSupervisors() {
		return supervisors;
	}

	public void setSupervisors(Set<Supervisor> supervisors) {
		this.supervisors = supervisors;
	}

	public SubtaskForm toSubTaskForm() {
		SubtaskForm subTaskForm = new SubtaskForm();
		subTaskForm.setId(id);
		subTaskForm.setSubtaskName(subtaskName);
		subTaskForm.setOffice(office == null ? "" : office.name());
		subTaskForm.setTargetLevel(getTargetLevel());
		subTaskForm.setTargetsManaged(isTargetsManaged);

		List<Long> taskIds = new ArrayList<Long>();
		for (Task t : tasks) {

			taskIds.add(t.getId());
		}

		// while subtasks have a many to many resaltionship with subtasks here we want
		// them to have one to
		// one many to many relationship will help when moving subtasks across tasks by
		// editing the task in the edit subtask form
		subTaskForm.setTaskId(taskIds.get(0));

		subTaskForm.setUnitType(unitType);
		subTaskForm.setTargetProductivity(targetProductivity);
		subTaskForm.setSubTaskStatus(subTaskStatus);
		subTaskForm.setUpperBoundProductivity(upperBoundProductivity);

		List<Long> supervisorIds = new ArrayList<Long>();
		for (Supervisor s : supervisors) {
			supervisorIds.add(s.getId());
		}
		subTaskForm.setSupervisorIds(supervisorIds);

		return subTaskForm;
	}

	public List<Productivity> getProductivities() {
		return productivities;
	}

	public void setProductivities(List<Productivity> productivities) {
		this.productivities = productivities;
	}

	/** False for leave, downtime and hours-only subtasks: they have no target to meet. */
	@com.fasterxml.jackson.annotation.JsonIgnore
	@jakarta.persistence.Transient
	public boolean isMeasured() {
		return ddd.wave.config.CompanyActivity.isMeasured(this);
	}

	/** Measured for work with these units: HOURS subtasks count when units were logged. */
	public boolean isMeasured(long units) {
		return ddd.wave.config.CompanyActivity.isMeasured(this, units);
	}

	public UnitType getUnitType() {
		return unitType;
	}

	public void setUnitType(UnitType unitType) {
		this.unitType = unitType;
	}

	public int getTargetProductivity() {
		return targetProductivity;
	}

	public void setTargetProductivity(int targetProductivity) {
		this.targetProductivity = targetProductivity;
	}

	public SubTaskStatus getSubTaskStatus() {
		return subTaskStatus;
	}

	public void setSubTaskStatus(SubTaskStatus subTaskStatus) {
		this.subTaskStatus = subTaskStatus;
	}

	public int getUpperBoundProductivity() {
		return upperBoundProductivity;
	}

	public void setUpperBoundProductivity(int upperBoundProductivity) {
		this.upperBoundProductivity = upperBoundProductivity;
	}

	public List<Long> getTaskIds() {

		Set<Long> taskList = new HashSet<>();
		for (Task t : tasks) {
			taskList.add(t.getId());
		}
		return new ArrayList<Long>(taskList);
	}

	public List<String> getTaskNames() {

		Set<String> taskList = new HashSet<>();
		for (Task t : tasks) {
			taskList.add(t.getTaskName());
		}
		return new ArrayList<String>(taskList);
	}

	public List<String> getProjectNames() {
		Set<String> projectNames = new HashSet<>();
		if (tasks == null) {
			return new ArrayList<>(projectNames);
		}

		for (Task t : tasks) {
			if (t == null || t.getProjects() == null) {
				continue;
			}
			for (Project p : t.getProjects()) {
				if (p == null) {
					continue;
				}
				String name = (p.getProjectName() != null) ? p.getProjectName() : "(Unnamed Project)";
				projectNames.add(name);
			}
		}

		return new ArrayList<>(projectNames);
	}

	public List<String> getProjectCodes() {
		Set<String> projectIds = new HashSet<>();
		if (tasks == null) {
			return new ArrayList<>(projectIds);
		}

		for (Task t : tasks) {
			if (t == null || t.getProjects() == null) {
				continue;
			}
			for (Project p : t.getProjects()) {
				if (p == null) {
					continue;
				}
				String projectId = (p.getProjectCode() != null) ? p.getProjectCode() : "No Project Code";
				projectIds.add(projectId);
			}
		}
		return new ArrayList<>(projectIds);
	}

	public List<String> getOfficeNames() {
		Set<String> officeNames = new HashSet<>();
		if (office != null) return new ArrayList<>(List.of(office.name()));
		for (Task t : tasks) {

			officeNames.addAll(t.getOfficeNames());
		}
		return new ArrayList<String>(officeNames);
	}

	// ---- helper methods for bidirectional consistency ----

	public void addTask(Task task) {
		if (task != null) {
			task.addSubtask(this); // Task is the owning side of task<->subtask
		}
	}

	public void removeTask(Task task) {
		if (task != null) {
			task.removeSubtask(this);
		}
	}

	public void addSupervisor(Supervisor supervisor) {
		if (supervisor != null) {
			if (supervisors.add(supervisor)) {
				supervisor.getSubtasks().add(this);
			}
		}
	}

	public void removeSupervisor(Supervisor supervisor) {
		if (supervisor != null) {
			if (supervisors.remove(supervisor)) {
				supervisor.getSubtasks().remove(this);
			}
		}
	}

	public String getTargetLevel() {
		return targetLevel;
	}

	public void setTargetLevel(String targetLevel) {
		this.targetLevel = targetLevel;
	}

	public boolean isTargetsManaged() {
		return isTargetsManaged;
	}

	public void setIsTargetsManaged(boolean isTargetsManaged) {
		this.isTargetsManaged = isTargetsManaged;
	}
}