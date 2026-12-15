package ddd.wave.bind;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public class EmployeeForm {
	private Long id; 
    @NotBlank(message = "Full name is required.")
    private String fullName;
    @NotBlank(message = "Staff ID is required.")
    private String employeeId;
    @NotBlank(message = "Email is required.")
    @Email(message = "Enter a valid email address, e.g. name@digitaldividedata.com.")
    private String email;
    @NotEmpty(message = "Select at least one subtask.")
    private List<Long> subtaskIds; // For selected subtask IDs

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

    public String getEmployeeId() {
        return employeeId;
    }
    public void setEmployeeId(String employeeId) {
        this.employeeId = employeeId;
    }

    public String getEmail() {
        return email;
    }
    public void setEmail(String email) {
        this.email = email;
    }

    public List<Long> getSubtaskIds() {
        return subtaskIds;
    }
    public void setSubtaskIds(List<Long> subtaskIds) {
        this.subtaskIds = subtaskIds;
    }
}
