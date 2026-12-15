package ddd.wave.bind;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import ddd.wave.entity.Admin;

public class AdminForm {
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
