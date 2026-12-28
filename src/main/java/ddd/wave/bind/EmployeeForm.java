package ddd.wave.bind;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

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
    private List<Long> subtaskIds; // For selected subtask IDs
    private List<Long> projectIds; // projects the person is on
    private List<String> limits; // "t:<task>" or "s:<subtask>": the only work they may pick (admins)

    public List<Long> getProjectIds() {
        return projectIds;
    }

    public void setProjectIds(List<Long> projectIds) {
        this.projectIds = projectIds;
    }

    public List<String> getLimits() {
        return limits;
    }

    public void setLimits(List<String> limits) {
        this.limits = limits;
    }

    private String office; // NBO, PNH or VTE

    public String getOffice() {
        return office;
    }

    public void setOffice(String office) {
        this.office = office;
    }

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
