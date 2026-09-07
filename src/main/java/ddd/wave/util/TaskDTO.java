package ddd.wave.util;

public class TaskDTO {
	private Long id;
	private String taskName;

	public TaskDTO(Long id, String taskName) {
		this.id = id;
		this.taskName = taskName;
	}

	public Long getId() {
		return id;
	}

	public String getTaskName() {
		return taskName;
	}
}
