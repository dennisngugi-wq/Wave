package ddd.wave.entity;

import java.util.HashSet;
import java.util.Set;

import ddd.wave.bind.ProjectManagerForm;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;

@Entity
public class ProjectManager extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToMany
	@JoinTable(name = "project_manager_task", joinColumns = @JoinColumn(name = "project_manager_id"), inverseJoinColumns = @JoinColumn(name = "task_id"))
	private Set<Task> tasks = new HashSet<>();

	public Set<Task> getTasks() {
		return tasks;
	}

	public void setTasks(Set<Task> tasks) {
		this.tasks = tasks;
	}

	public ProjectManagerForm toProjectManagerForm() {

		ProjectManagerForm projectMangerForm = new ProjectManagerForm();
		projectMangerForm.setFullName(getFullName());
		projectMangerForm.setEmail(getEmail());
		projectMangerForm.setUsername(getUsername());
		projectMangerForm.setId(getId());
		return projectMangerForm;
	}
}
