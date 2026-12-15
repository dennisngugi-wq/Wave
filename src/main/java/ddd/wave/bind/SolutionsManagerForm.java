package ddd.wave.bind;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import ddd.wave.entity.SolutionsManager;

public class SolutionsManagerForm {

	private Long id;
	@NotBlank(message = "Full name is required.")
	private String fullName;
	@NotBlank(message = "Username is required.")
	private String username;
	@NotBlank(message = "Email is required.")
	@Email(message = "Enter a valid email address, e.g. name@digitaldividedata.com.")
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
	public SolutionsManager toSolutionsManager() {
		SolutionsManager solutionsManager = new SolutionsManager();
		solutionsManager.setFullName(fullName);
		solutionsManager.setUsername(username);
		solutionsManager.setEmail(email);
		solutionsManager.setId(id);
		return solutionsManager;
	}
}
