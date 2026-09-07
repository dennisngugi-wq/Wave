package ddd.wave.bind;

public class SetTargetForm {

	private Long selectedSubtaskId;
	private Long selectedProjectId;
	private Long selectedTaskId;
	private int target;
	private int upperBound;

	public Long getSelectedSubtaskId() {
		return selectedSubtaskId;
	}

	public void setSelectedSubtaskId(Long selectedSubtaskId) {
		this.selectedSubtaskId = selectedSubtaskId;
	}

	public Long getSelectedProjectId() {
		return selectedProjectId;
	}

	public void setSelectedProjectId(Long selectedProjectId) {
		this.selectedProjectId = selectedProjectId;
	}

	public Long getSelectedTaskId() {
		return selectedTaskId;
	}

	public void setSelectedTaskId(Long selectedTaskId) {
		this.selectedTaskId = selectedTaskId;
	}

	public int getTarget() {
		return target;
	}

	public void setTarget(int target) {
		this.target = target;
	}

	public int getUpperBound() {
		return upperBound;
	}

	public void setUpperBound(int upperBound) {
		this.upperBound = upperBound;
	}

}
