package ddd.wave.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.util.SubTaskStatus;
import ddd.wave.util.UnitType;

/**
 * "Company Downtime" and "Project Down Time" are two tasks every project has; what was done is the subtask. A project
 * is linked to them the first time its tasks are listed, so new and imported projects get them too.
 */
@Service
public class SharedDowntime {

	public static final String COMPANY_TASK = "Company Downtime", PROJECT_TASK = "Project Down Time";

	private final TaskRepository tasks;
	private final SubtaskRepository subtasks;
	private final JdbcTemplate jdbc;

	public SharedDowntime(TaskRepository tasks, SubtaskRepository subtasks, JdbcTemplate jdbc) {
		this.tasks = tasks;
		this.subtasks = subtasks;
		this.jdbc = jdbc;
	}

	/** Creates the two tasks and any of their options that are missing. */
	@EventListener(ApplicationReadyEvent.class)
	@Transactional
	public void ensure() {
		List<String> company = new ArrayList<>(List.of("Public Holiday"));
		company.addAll(CompanyActivity.LEAVE_TYPES);
		company.addAll(List.of("Meeting", "Team Engagement", "Training (Operator)"));
		List<String> project = List.of("Meeting", "Client Technical Downtime", "3rd Party Tool Technical Downtime",
				"DDD Technical Downtime", "Idle Time (No work)", "Practice work", "Break Time");
		Map<String, Subtask> made = new LinkedHashMap<>(); // one "Meeting" serves both
		List<Task> all = tasks.findAll();
		fill(all, COMPANY_TASK, company, made);
		fill(all, PROJECT_TASK, project, made);
	}

	private void fill(List<Task> all, String name, List<String> options, Map<String, Subtask> made) {
		Task task = all.stream().filter(t -> name.equalsIgnoreCase(t.getTaskName().trim())).findFirst().orElseGet(() -> {
			Task t = new Task();
			t.setTaskName(name);
			return tasks.save(t);
		});
		subtasks.findByTasks_Id(task.getId()).forEach(s -> made.put(s.getSubtaskName().trim(), s));
		for (String option : options) {
			if (task.getSubtasks().stream().anyMatch(s -> option.equalsIgnoreCase(s.getSubtaskName().trim()))) continue;
			task.getSubtasks().add(made.computeIfAbsent(option, n -> {
				Subtask s = new Subtask();
				s.setSubtaskName(n);
				s.setUnitType(UnitType.HOURS);
				s.setSubTaskStatus(SubTaskStatus.OPEN);
				s.setTargetLevel("Not Managed");
				return subtasks.save(s);
			}));
		}
		tasks.save(task);
	}

	/** Gives this project the two shared tasks, if it does not have them yet. */
	public void link(Long projectId) {
		for (String name : List.of(COMPANY_TASK, PROJECT_TASK)) {
			jdbc.update("insert into task_project (task_id, project_id) select t.id, p.id from project p join "
					+ "(select min(id) id from task where trim(task_name) = ?) t on t.id is not null where p.id = ? "
					+ "and not exists (select 1 from task_project x where x.task_id = t.id and x.project_id = p.id)", name, projectId);
		}
	}
}
