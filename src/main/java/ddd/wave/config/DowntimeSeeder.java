package ddd.wave.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.entity.Client;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Project;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.util.UnitType;
import ddd.wave.repo.ClientRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;

/**
 * Seeds downtime and the company project (leave, meetings, training). At startup it only runs while the company
 * project is missing, so items an admin later removes stay removed. The admin button runs it again on demand.
 */
@Component
public class DowntimeSeeder {

	private final ProjectRepository projects;
	private final TaskRepository tasks;
	private final SubtaskRepository subtasks;
	private final EmployeeRepository employees;
	private final ClientRepository clients;
	private final String taskName;
	private final List<String> subtaskNames;
	private final boolean seedAtStartup;

	public DowntimeSeeder(ProjectRepository projects, TaskRepository tasks, SubtaskRepository subtasks,
			EmployeeRepository employees, ClientRepository clients, @Value("${wave.default.taskNames}") String taskName,
			@Value("${wave.default.subtaskNames}") List<String> subtaskNames,
			@Value("${wave.seed.downtime:false}") boolean seedAtStartup) {
		this.projects = projects;
		this.tasks = tasks;
		this.subtasks = subtasks;
		this.employees = employees;
		this.clients = clients;
		this.taskName = taskName;
		this.subtaskNames = subtaskNames;
		this.seedAtStartup = seedAtStartup;
	}

	/** Runs after the other seeders, so their projects and employees get downtime too. */
	@EventListener(ApplicationReadyEvent.class)
	@Transactional
	public void seedOnStartup() {
		// Off unless wave.seed.downtime=true: live data has its own downtime tasks and must not get these added.
		if (!seedAtStartup) return;
		if (projects.findAll().stream().noneMatch(p -> CompanyActivity.PROJECT.equals(p.getProjectName()))) {
			System.out.println("[DowntimeSeeder] " + seed());
		}
	}

	@Transactional
	public String seed() {
		Task task = tasks.findByTaskName(taskName).orElseGet(() -> {
			Task t = new Task();
			t.setTaskName(taskName);
			return tasks.save(t);
		});
		int projectsAdded = 0;
		for (Project p : projects.findAll()) {
			if (!CompanyActivity.PROJECT.equals(p.getProjectName()) && !p.getTasks().contains(task)) {
				p.getTasks().add(task);
				projects.save(p);
				projectsAdded++;
			}
		}
		List<Employee> staff = employees.findAll().stream().filter(e -> !e.isArchived()).toList();
		int assigned = 0;
		for (String name : subtaskNames) {
			Subtask subtask = subtasks.findBySubtaskName(name);
			if (subtask == null) {
				subtask = new Subtask();
				subtask.setSubtaskName(name);
				subtask.setUnitType(UnitType.HOURS);
				subtask.setSubTaskStatus(SubTaskStatus.OPEN);
				subtask.setTargetProductivity(60);
				subtask.setUpperBoundProductivity(61);
				subtask.setTargetLevel("Not Managed");
				subtask = subtasks.save(subtask);
			}
			task.getSubtasks().add(subtask);
			for (Employee e : staff) {
				if (!subtask.getEmployees().contains(e)) {
					subtask.getEmployees().add(e);
					assigned++;
				}
			}
			subtasks.save(subtask);
		}
		tasks.save(task);
		int leaveAdded = addLeave();
		return "Downtime added to " + projectsAdded + " project(s); " + assigned + " employee assignment(s) made; "
				+ leaveAdded + " leave type(s) added.";
	}

	/** Company Downtime > group > type. Nobody is assigned: every employee can pick these. */
	private int addLeave() {
		Project company = projects.findAll().stream().filter(p -> CompanyActivity.PROJECT.equals(p.getProjectName()))
				.findFirst().orElseGet(() -> {
					Client client = clients.findByClientCode("DDD").orElseGet(() -> {
						Client c = new Client();
						c.setClientCode("DDD");
						c.setClientName("Digital Divide Data");
						return clients.save(c);
					});
					Project p = new Project();
					p.setProjectCode("COMPANY");
					p.setProjectName(CompanyActivity.PROJECT);
					p.setClient(client);
					return projects.save(p);
				});
		java.util.Map<String, Subtask> made = new java.util.HashMap<>(); // "Sick Leave" sits under both groups
		company.getTasks().forEach(t -> t.getSubtasks().forEach(s -> made.put(s.getSubtaskName(), s)));
		int added = 0;
		for (var group : CompanyActivity.LEAVE.entrySet()) {
			Task leave = company.getTasks().stream().filter(t -> group.getKey().equals(t.getTaskName())).findFirst()
					.orElseGet(() -> {
						Task t = new Task();
						t.setTaskName(group.getKey());
						t = tasks.save(t);
						company.getTasks().add(t);
						return t;
					});
			for (String name : group.getValue()) {
				if (leave.getSubtasks().stream().anyMatch(s -> name.equals(s.getSubtaskName()))) continue;
				leave.getSubtasks().add(made.computeIfAbsent(name, n -> {
					Subtask existing = subtasks.findBySubtaskName(n); // "Meeting" is also a downtime type
					if (existing != null) return existing;
					Subtask s = new Subtask();
					s.setSubtaskName(n);
					s.setUnitType(UnitType.HOURS);
					s.setSubTaskStatus(SubTaskStatus.OPEN);
					s.setTargetLevel("Not Managed");
					return subtasks.save(s);
				}));
				added++;
			}
			tasks.save(leave);
		}
		projects.save(company);
		return added;
	}
}
