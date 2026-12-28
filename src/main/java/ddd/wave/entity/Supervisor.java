package ddd.wave.entity;

import java.util.HashSet;
import java.util.Set;

import ddd.wave.bind.SupervisorForm;
import jakarta.persistence.DiscriminatorValue;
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

@Entity
@DiscriminatorValue("Supervisor")
public class Supervisor extends User {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	
	@ManyToMany
	@JoinTable(name = "supervisor_subtask", joinColumns = @JoinColumn(name = "supervisor_id"), inverseJoinColumns = @JoinColumn(name = "subtask_id"))
	private Set<Subtask> subtasks = new HashSet<>();

	/** The office's main supervisor: oversees every project of the office and its project supervisors. */
	@Column(name = "office_supervisor")
	private Boolean officeSupervisor;

	/** Main supervisor: of one office, or of every office when no office is set (the overall supervisor). */
	public boolean isOfficeSupervisor() {
		return Boolean.TRUE.equals(officeSupervisor);
	}

	public boolean isOverallSupervisor() {
		return Boolean.TRUE.equals(officeSupervisor) && getOffice() == null;
	}

	/** "NBO", or "all offices" for the overall supervisor. */
	public String getScopeLabel() {
		return getOffice() == null ? "all offices" : getOffice().name();
	}

	public void setOfficeSupervisor(boolean officeSupervisor) {
		this.officeSupervisor = officeSupervisor;
	}

	public SupervisorForm toSupervisorForm() {

		SupervisorForm supervisorForm = new SupervisorForm();
		supervisorForm.setFullName(getFullName());
		supervisorForm.setEmail(getEmail());
		supervisorForm.setUsername(getUsername());
		supervisorForm.setId(getId());
		supervisorForm.setOffice(getOffice() == null ? "" : getOffice().name());
		return supervisorForm;
	}

	public Set<Subtask> getSubtasks() {  
		return subtasks;
	}

	public void setSubtasks(Set<Subtask> subtasks) { 
		this.subtasks = subtasks;
	}
}
