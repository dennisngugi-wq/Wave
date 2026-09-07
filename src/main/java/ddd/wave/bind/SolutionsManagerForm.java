package ddd.wave.bind;

import ddd.wave.entity.SolutionsManager;

public class SolutionsManagerForm {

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
	public SolutionsManager toSolutionsManager() {
		SolutionsManager solutionsManager = new SolutionsManager();
		solutionsManager.setFullName(fullName);
		solutionsManager.setUsername(username);
		solutionsManager.setEmail(email);
		solutionsManager.setId(id);
		return solutionsManager;
	}
}
