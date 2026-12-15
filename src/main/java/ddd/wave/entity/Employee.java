package ddd.wave.entity;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.OneToMany;

@Entity
public class Employee extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToMany(mappedBy = "employees")
	private List<Subtask> subtasks=new ArrayList<>();

	// Constructors
	public Employee() {
	}

	@OneToMany(mappedBy = "employee", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<Productivity> productivityRecords;

	public List<Productivity> getProductivityRecords() {
		return productivityRecords;
	}

	public void setProductivityRecords(List<Productivity> productivityRecords) {
		this.productivityRecords = productivityRecords;
	}

	public List<Subtask> getSubtasks() {  
		return subtasks;
	}

	public void setSubtasks(List<Subtask> subtasks) {   
		this.subtasks = subtasks;
	}

	// What this person is assigned to, for the People list. Downtime and leave are open to everyone, so they are left out.
	private static boolean isRealWork(Task t) {
		return !"Project Down Time".equalsIgnoreCase(t.getTaskName()) && t.getProjects().stream()
				.anyMatch(p -> !ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()));
	}

	public List<String> getAssignedSubtaskNames() {
		return subtasks.stream().filter(s -> s.getTasks().stream().anyMatch(Employee::isRealWork))
				.map(Subtask::getSubtaskName).distinct().sorted().toList();
	}

	public List<String> getAssignedTaskNames() {
		return subtasks.stream().flatMap(s -> s.getTasks().stream()).filter(Employee::isRealWork).map(Task::getTaskName)
				.distinct().sorted().toList();
	}

	public List<String> getAssignedProjectNames() {
		return subtasks.stream().flatMap(s -> s.getTasks().stream()).filter(Employee::isRealWork)
				.flatMap(t -> t.getProjects().stream())
				.filter(p -> !p.isArchived() && !ddd.wave.config.CompanyActivity.PROJECT.equals(p.getProjectName()))
				.map(Project::getProjectName).distinct().sorted().toList();
	}
}
