package ddd.wave.entity;

import java.util.HashSet;
import java.util.Set;

import ddd.wave.bind.SupervisorForm;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;

@Entity
@DiscriminatorValue("Supervisor")
public class Supervisor extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	
	@ManyToMany
	@JoinTable(name = "supervisor_subtask", joinColumns = @JoinColumn(name = "supervisor_id"), inverseJoinColumns = @JoinColumn(name = "subtask_id"))
	private Set<Subtask> subtasks = new HashSet<>();

	public SupervisorForm toSupervisorForm() {

		SupervisorForm supervisorForm = new SupervisorForm();
		supervisorForm.setFullName(getFullName());
		supervisorForm.setEmail(getEmail());
		supervisorForm.setUsername(getUsername());
		supervisorForm.setId(getId());
		return supervisorForm;
	}

	public Set<Subtask> getSubtasks() {  
		return subtasks;
	}

	public void setSubtasks(Set<Subtask> subtasks) { 
		this.subtasks = subtasks;
	}
}
