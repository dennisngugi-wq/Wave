package ddd.wave.bind;

import ddd.wave.entity.Supervisor;

public class SupervisorForm {

	// private Long id;
	private Long id;
	private String fullName;
	private String username;
	private String email;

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
