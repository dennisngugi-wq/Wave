package ddd.wave.util;
public class ProjectDTO {
    private Long id;
    private String projectName;

    // constructor, getters, setters

    public ProjectDTO(Long id, String projectName) {
        this.id = id;
        this.projectName = projectName;
    }

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getProjectName() {
		return projectName;
	}

	public void setProjectName(String projectName) {
		this.projectName = projectName;
	}
}
