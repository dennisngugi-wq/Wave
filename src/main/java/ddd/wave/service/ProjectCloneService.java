package ddd.wave.service;

import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectManager;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.ProjectManagerRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.TaskRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Service
public class ProjectCloneService {

	@Autowired
	private ProjectRepository projectRepository;
	@Autowired
	private TaskRepository taskRepository;
	@Autowired
	private SubtaskRepository subtaskRepository;
	@Autowired
	private ProjectManagerRepository projectManagerRepository;
	@Autowired
	private SupervisorRepository supervisorRepository;

	@PersistenceContext
	private EntityManager entityManager;

	// Same name you use in add-project flow; make it a property if you like
	@org.springframework.beans.factory.annotation.Value("${app.default-task-name:Project Down Time}")
	private String defaultTaskName;

	@Transactional
	public Project cloneProject(Project original, String newProjectName, String newProjectCode) {

		// 1) Clone project shell
		Project clonedProject = new Project();
		clonedProject.setClient(original.getClient());
		clonedProject.setProjectName(newProjectName);
		clonedProject.setProjectCode(newProjectCode);
		clonedProject.setSubTaskStatus(original.getSubTaskStatus());
		clonedProject.setOffice(original.getOffice());
		clonedProject.setServiceLine(original.getServiceLine());

		// Save early to get ID
		projectRepository.save(clonedProject);

		// We'll collect all tasks (cloned + shared default) here
		Set<Task> clonedTasks = new java.util.HashSet<>();

		for (Task originalTask : original.getTasks()) {

			// ✅ SPECIAL CASE: shared default task — DO NOT CLONE
			if (defaultTaskName.equalsIgnoreCase(originalTask.getTaskName())) {
				// fetch the single shared default task
				Task sharedDefault = taskRepository.findByTaskName(defaultTaskName)
						.orElseThrow(() -> new IllegalStateException(
								"Default task '%s' not found. Ensure it's created in add-project flow."
										.formatted(defaultTaskName)));

				// attach the cloned project to the shared task (both sides)
				if (!sharedDefault.getProjects().contains(clonedProject)) {
					sharedDefault.getProjects().add(clonedProject);
				}
				if (!clonedProject.getTasks().contains(sharedDefault)) {
					clonedProject.getTasks().add(sharedDefault);
				}

				// don’t touch default subtasks or managers here—they’re shared already
				clonedTasks.add(sharedDefault);
				continue; // skip normal cloning logic
			}

			// ✅ NORMAL TASKS: clone like before
			Task clonedTask = new Task();
			clonedTask.setTaskName(originalTask.getTaskName());
			clonedTask.addProject(clonedProject); // bidirectional
			clonedTask = taskRepository.save(clonedTask); // save early

			// copy managers (owning side)
			for (ProjectManager manager : originalTask.getManagers()) {
				if (!manager.getTasks().contains(clonedTask)) {
					manager.getTasks().add(clonedTask);
				}
				if (!clonedTask.getManagers().contains(manager)) {
					clonedTask.getManagers().add(manager);
				}
				projectManagerRepository.save(manager);
			}

			Set<Subtask> clonedSubtasks = new java.util.HashSet<>();

			for (Subtask originalSubtask : originalTask.getSubtasks()) {
				// (We are not in default task branch, so safe to clone)
				Subtask clonedSubtask = new Subtask();
				clonedSubtask.setSubtaskName(originalSubtask.getSubtaskName());
				clonedSubtask.setUnitType(originalSubtask.getUnitType());
				clonedSubtask.setTargetProductivity(originalSubtask.getTargetProductivity());
				clonedSubtask.setUpperBoundProductivity(originalSubtask.getUpperBoundProductivity());
				clonedSubtask.setSubTaskStatus(originalSubtask.getSubTaskStatus());

				clonedSubtask.addTask(clonedTask); // assign task first
				clonedSubtask = subtaskRepository.save(clonedSubtask); // save first

				// copy supervisor links
				for (Supervisor supervisor : originalSubtask.getSupervisors()) {
					if (!supervisor.getSubtasks().contains(clonedSubtask)) {
						supervisor.getSubtasks().add(clonedSubtask); // owning side
					}
					if (!clonedSubtask.getSupervisors().contains(supervisor)) {
						clonedSubtask.getSupervisors().add(supervisor); // inverse side (optional)
					}
					supervisorRepository.save(supervisor);
				}

				clonedSubtasks.add(clonedSubtask);
			}

			clonedTask.setSubtasks(clonedSubtasks);
			taskRepository.save(clonedTask);
			clonedTasks.add(clonedTask);
		}

		// Link tasks to project (includes the shared default task we added above)
		clonedProject.setTasks(clonedTasks);
		projectRepository.save(clonedProject);

		entityManager.flush();
		entityManager.clear();

		return projectRepository.findById(clonedProject.getId()).orElse(clonedProject);
	}
}
