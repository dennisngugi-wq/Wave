package ddd.wave.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.entity.Task;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;

/**
 * What a supervisor oversees. A project supervisor: the subtasks they are assigned. An office supervisor: those, plus
 * every subtask of the office's active projects (shared downtime left out, since it covers every office).
 */
@Service
public class SupervisorScope {

	private final SupervisorRepository supervisors;
	private final SubtaskRepository subtasks;
	private final ProjectRepository projects;

	@org.springframework.beans.factory.annotation.Autowired
	private org.springframework.jdbc.core.JdbcTemplate jdbc;

	@org.springframework.beans.factory.annotation.Autowired
	private OfficeScope officeScope;

	/** Whether any project this subtask sits under is at the office. */
	private static boolean at(Subtask s, ddd.wave.util.Office office) {
		return s.getTasks().stream().anyMatch(t -> t.getProjects().stream().anyMatch(p -> t.officeOr(p) == office));
	}

	/** Projects a Project Manager leads or manages a task of. */
	private List<Long> managedProjects(String username) {
		return jdbc.queryForList("select l.project_id from project_lead l join `user` u on u.id = l.user_id "
				+ "where u.username = ? and l.kind = 'MANAGER' union select tp.project_id from project_manager_task pm "
				+ "join task_project tp on tp.task_id = pm.task_id join `user` u on u.id = pm.project_manager_id where u.username = ?",
				Long.class, username, username);
	}

	/**
	 * For a Supervisor or Project Manager with an office: the projects assigned to them that are at that office, with or
	 * without subtasks yet. Null when no office narrows them.
	 */
	@Transactional(readOnly = true)
	public java.util.Set<Long> officeProjects(String username) {
		ddd.wave.util.Office own = officeScope.narrowed(username);
		if (own == null) return null;
		java.util.Set<Long> assigned = new java.util.HashSet<>(managedProjects(username));
		assigned.addAll(jdbc.queryForList("select l.project_id from project_lead l join `user` u on u.id = l.user_id "
				+ "where u.username = ? and l.kind = 'SUPERVISOR'", Long.class, username));
		for (Subtask s : subtasks.findAllBySupervisorUsername(username)) {
			s.getTasks().forEach(t -> t.getProjects().forEach(p -> assigned.add(p.getId())));
		}
		officeWork(find(username)).forEach(w -> assigned.add(w.project().getId()));
		java.util.Set<Long> out = new java.util.HashSet<>();
		for (Project p : projects.findAllById(assigned)) {
			if (p.getOffice() == own || p.getTasks().stream().anyMatch(t -> t.officeOr(p) == own)) out.add(p.getId());
		}
		return out;
	}

	public SupervisorScope(SupervisorRepository supervisors, SubtaskRepository subtasks, ProjectRepository projects) {
		this.supervisors = supervisors;
		this.subtasks = subtasks;
		this.projects = projects;
	}

	/** One line of work: a subtask as it appears under a project and task. */
	public record Work(Project project, Task task, Subtask subtask) {
	}

	public Supervisor find(String username) {
		return username == null ? null : supervisors.findByUsername(username);
	}

	public boolean isOfficeSupervisor(String username) {
		Supervisor s = find(username);
		return s != null && s.isOfficeSupervisor();
	}

	/** Every subtask the supervisor oversees, their own assignments first. */
	@Transactional(readOnly = true)
	public List<Subtask> subtasksOf(String username) {
		Map<Long, Subtask> out = new LinkedHashMap<>();
		subtasks.findAllBySupervisorUsername(username).forEach(s -> out.put(s.getId(), s));
		officeWork(find(username)).forEach(w -> out.putIfAbsent(w.subtask().getId(), w.subtask()));
		ddd.wave.util.Office own = officeScope.narrowed(username);
		if (own != null) {
			out.values().removeIf(s -> !at(s, own));
			// workOf is already narrowed, and holds the work of led and managed projects too
			workOf(username).forEach(w -> out.putIfAbsent(w.subtask().getId(), w.subtask()));
		}
		return new ArrayList<>(out.values());
	}

	/** The real work of an office supervisor's office: active projects, their tasks and subtasks. Empty otherwise. */
	@Transactional(readOnly = true)
	public List<Work> officeWork(Supervisor supervisor) {
		List<Work> out = new ArrayList<>();
		if (supervisor == null || !supervisor.isOfficeSupervisor()) return out;
		for (Project p : projects.findAll()) {
			if (p.isArchived()) continue;
			for (Task t : p.getTasks()) {
				if (CompanyActivity.isSharedDowntimeTask(t.getTaskName())) continue;
				// A task can belong to another office than its project.
				if (!supervisor.isOverallSupervisor() && t.officeOr(p) != supervisor.getOffice()) continue;
				for (Subtask s : t.getSubtasks()) out.add(new Work(p, t, s));
			}
		}
		return out;
	}

	/** People assigned to a project that holds work this supervisor oversees. */
	@Transactional(readOnly = true)
	public java.util.Set<Long> projectPeople(String username) {
		java.util.Set<Long> mine = new java.util.HashSet<>();
		for (Work w : workOf(username)) mine.add(w.project().getId());
		java.util.Set<Long> people = new java.util.HashSet<>();
		jdbc.query("select project_id, employee_id from project_assignment", rs -> {
			if (mine.contains(rs.getLong(1))) people.add(rs.getLong(2));
		});
		ddd.wave.util.Office own = officeScope.narrowed(username);
		if (own != null && !people.isEmpty()) {
			jdbc.queryForList("select id from `user` where office is not null and office <> ?", Long.class, own.name())
					.forEach(people::remove);
		}
		return people;
	}

	/** Whether the supervisor oversees this subtask (own assignment or their office's). */
	@Transactional(readOnly = true)
	public boolean oversees(String username, Long subtaskId) {
		return subtaskId != null && subtasksOf(username).stream().anyMatch(s -> subtaskId.equals(s.getId()));
	}

	/** Real work (no shared downtime, no archived project) the supervisor oversees, one line per project and task. */
	@Transactional(readOnly = true)
	public List<Work> workOf(String username) {
		Supervisor sup = find(username);
		Map<String, Work> out = new LinkedHashMap<>();
		for (Subtask s : subtasks.findAllBySupervisorUsername(username)) {
			for (Task t : s.getTasks()) {
				if (CompanyActivity.isSharedDowntimeTask(t.getTaskName())) continue;
				for (Project p : t.getProjects()) {
					if (!p.isArchived()) out.putIfAbsent(p.getId() + "/" + t.getId() + "/" + s.getId(), new Work(p, t, s));
				}
			}
		}
		if (sup != null) {
			for (Long pid : jdbc.queryForList("select project_id from project_lead where user_id = ? and kind = 'SUPERVISOR'", Long.class, sup.getId())) {
				projects.findById(pid).filter(p -> !p.isArchived()).ifPresent(p -> p.getTasks().stream()
						.filter(t -> !CompanyActivity.isSharedDowntimeTask(t.getTaskName()))
						.forEach(t -> t.getSubtasks().forEach(s -> out.putIfAbsent(p.getId() + "/" + t.getId() + "/" + s.getId(), new Work(p, t, s)))));
			}
		}
		for (Work w : officeWork(sup)) {
			out.putIfAbsent(w.project().getId() + "/" + w.task().getId() + "/" + w.subtask().getId(), w);
		}
		ddd.wave.util.Office own = officeScope.narrowed(username);
		if (own != null) {
			for (Long pid : managedProjects(username)) {
				projects.findById(pid).filter(p -> !p.isArchived()).ifPresent(p -> p.getTasks().stream()
						.filter(t -> !CompanyActivity.isSharedDowntimeTask(t.getTaskName()))
						.forEach(t -> t.getSubtasks().forEach(s -> out.putIfAbsent(p.getId() + "/" + t.getId() + "/" + s.getId(), new Work(p, t, s)))));
			}
			out.values().removeIf(w -> w.task().officeOr(w.project()) != own);
		}
		return new ArrayList<>(out.values());
	}
}
