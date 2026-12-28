package ddd.wave.entity;

import java.util.HashSet;
import java.util.Set;

import ddd.wave.bind.ProjectForm;
import ddd.wave.util.Office;
import ddd.wave.util.ServiceLine;
import ddd.wave.util.SubTaskStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;

@Entity
public class Project {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(unique = true, nullable = false)
	private String projectCode;

	@Column(nullable = false)
	private String projectName;

	@ManyToOne
	@JoinColumn(name = "client_id", nullable = false)
	private Client client;
	
	@ManyToMany
	@JoinTable(
	    name = "task_project",
	    joinColumns = @JoinColumn(name = "project_id"),
	    inverseJoinColumns = @JoinColumn(name = "task_id")
	)
	private Set<Task> tasks = new HashSet<>();

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private SubTaskStatus subTaskStatus = SubTaskStatus.OPEN;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private Office office = Office.OTHER;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private ServiceLine serviceLine = ServiceLine.OTHER_SERVICES;
	
	@Column(nullable = false)
	private boolean archived = false;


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
	public Project() {
	}

	public Project(String projectName, Client client) {
		this.projectName = projectName;
		this.client = client;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	/** The number and the name, as shown everywhere. Use getBareName() to match names. */
	public String getProjectName() {
		return ddd.wave.util.Numbered.label(projectCode, projectName);
	}

	public String getBareName() {
		return projectName;
	}

	public void setProjectName(String projectName) {
		this.projectName = projectName;
	}

	public Client getClient() {
		return client;
	}

	public void setClient(Client client) {
		this.client = client;
	}

	public Set<Task> getTasks() {
		return tasks;
	}

	public void setTasks(Set<Task> tasks) {
		this.tasks = tasks;
	}

	public String getProjectCode() {
		return projectCode;
	}

	public void setProjectCode(String projectCode) {
		this.projectCode = projectCode;
	}

	public SubTaskStatus getSubTaskStatus() {
		return subTaskStatus;
	}

	public void setSubTaskStatus(SubTaskStatus subTaskStatus) {
		this.subTaskStatus = subTaskStatus;
	}

	public Office getOffice() {
		return office;
	}

	public void setOffice(Office office) {
		this.office = office;
	}

	public ServiceLine getServiceLine() {
		return serviceLine;
	}

	public void setServiceLine(ServiceLine serviceLine) {
		this.serviceLine = serviceLine;
	}

	/** Optional free text about the project. */
	@jakarta.persistence.Column(length = 1000)
	private String description;

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public ProjectForm toProjectForm() {

		ProjectForm projectForm = new ProjectForm();
		projectForm.setId(id);
		projectForm.setClientId(client.getId());
		projectForm.setProjectName(getProjectName());
		projectForm.setProjectCode(projectCode);
		projectForm.setDescription(description);
		projectForm.setSubTaskStatus(subTaskStatus);
		projectForm.setOffice(office.toString());
		projectForm.setServiceLine(serviceLine.toString());
		return projectForm;
	}

	// ---- helper for bidirectional sync ----
	public void addTask(Task task) {
		if (tasks.add(task)) {
			task.getProjects().add(this);
		}
	} 

	public void removeTask(Task task) {
		if (tasks.remove(task)) {
			task.getProjects().remove(this);
		}
	}

	// ---- equals / hashCode based on projectCode ----
	@Override
	public boolean equals(Object o) {
		if (this == o)
			return true;
		if (!(o instanceof Project))
			return false;
		Project other = (Project) o;
		return projectCode != null && projectCode.equals(other.projectCode);
	}

	@Override
	public int hashCode() {
		return projectCode != null ? projectCode.hashCode() : 0;
	}
	
	public boolean isArchived() {
	    return archived;
	}

	public void setArchived(boolean archived) {
	    this.archived = archived;
	}

}
