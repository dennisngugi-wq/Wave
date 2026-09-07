package ddd.wave.bind;

import ddd.wave.entity.Admin;

public class AdminForm {
	private String fullName;
	private String username;
	private String email;

	// Getters and Setters
	public String getFullName() {
		return fullName;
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

	// Add this method
	public Admin toAdmin() {
		Admin admin = new Admin();
		admin.setFullName(this.fullName);
		admin.setUsername(this.username);
		admin.setEmail(this.email);
		return admin;
	}
}
