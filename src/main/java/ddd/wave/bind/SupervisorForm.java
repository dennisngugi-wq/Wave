package ddd.wave.bind;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import ddd.wave.entity.Supervisor;

public class SupervisorForm {

	// private Long id;
	private Long id;
	@NotBlank(message = "Full name is required.")
	private String fullName;
	@NotBlank(message = "Username is required.")
	private String username;
	@NotBlank(message = "Email is required.")
	@Email(message = "Enter a valid email address, e.g. name@digitaldividedata.com.")
	private String email;

	private String office;

	// Getters and Setters

	public String getFullName() {
		return fullName;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public void setFullName(String fullName) {
		this.fullName = fullName;
	}

	public String getUsername() {
		return username;
	}

	public void setUsername(String username) {
		this.username = username;
	}

	public String getEmail() {
		return email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getOffice() {
		return office;
	}

	public void setOffice(String office) {
		this.office = office;
	}

	// Convert form to entity
	public Supervisor toSupervisor() {
		Supervisor supervisor = new Supervisor();
		supervisor.setFullName(fullName);
		supervisor.setUsername(username);
		supervisor.setEmail(email);
		supervisor.setId(id);
		return supervisor;
	}
}
