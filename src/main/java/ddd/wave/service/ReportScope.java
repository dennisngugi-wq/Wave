package ddd.wave.service;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Project;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.entity.User;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.util.Office;
import ddd.wave.util.SubTaskStatus;

/**
 * Which subtasks a person may report on, laid out project > task > subtask the way the report pages show them.
 * Super admins, managers and admins without an office: everything. An admin with an office: that office. Supervisors:
 * what they oversee (their office, or their own projects). Archived projects and closed subtasks are left out. Shared
 * downtime is one group at the end, for those who see every office.
 */
@Service
public class ReportScope {

	public record ProjectKey(String code, String name) {
	}

	public record TaskKey(Long id, String name) {
	}

	public record SubtaskRow(Long subtaskId, String subtaskName, String projectCode, String projectName, Long taskId,
			String taskName) {
	}

	public record Layout(Map<ProjectKey, Map<TaskKey, List<SubtaskRow>>> tree, Map<String, String> officeByCode,
			Set<Long> allowed, String scopeLabel, List<SupervisorScope.Work> work, boolean everyOffice) {
	}

	public static final String DOWNTIME_CODE = "DOWNTIME";

	private final ProjectRepository projects;
	private final UserRepository users;
	private final SupervisorScope supervisorScope;

	public ReportScope(ProjectRepository projects, UserRepository users, SupervisorScope supervisorScope) {
		this.projects = projects;
		this.users = users;
		this.supervisorScope = supervisorScope;
	}

	private static boolean has(Authentication auth, String role) {
		return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role));
	}

	@Transactional(readOnly = true)
	public Layout layoutFor(Authentication auth) {
		List<SupervisorScope.Work> work = new ArrayList<>();
		boolean everyOffice;
		String label;
		Office office = users.findByUsername(auth.getName()).map(User::getOffice).orElse(null);
		if (has(auth, "ROLE_SUPERADMIN") || has(auth, "ROLE_MANAGER") || has(auth, "ROLE_ADMIN")) {
			boolean superAdmin = has(auth, "ROLE_SUPERADMIN") || has(auth, "ROLE_SOLUTIONS");
			Office only = superAdmin ? null : (has(auth, "ROLE_ADMIN") ? office : null);
			everyOffice = only == null;
			label = everyOffice ? "All offices" : only.name();
			for (Project p : projects.findAll()) {
				if (p.isArchived()) continue;
				for (Task t : p.getTasks()) {
					if (CompanyActivity.isSharedDowntimeTask(t.getTaskName())) continue;
					if (only != null && t.officeOr(p) != only) continue;
					for (Subtask s : t.getSubtasks()) work.add(new SupervisorScope.Work(p, t, s));
				}
			}
		} else {
			var sup = supervisorScope.find(auth.getName());
			everyOffice = sup != null && sup.isOverallSupervisor();
			label = sup == null ? "Your work" : sup.isOfficeSupervisor() ? (everyOffice ? "All offices" : sup.getScopeLabel()) : "Your projects";
			work.addAll(supervisorScope.workOf(auth.getName()));
		}

		Collator c = Collator.getInstance();
		Comparator<String> byText = (a, b) -> c.compare(a == null ? "" : a, b == null ? "" : b);
		List<SubtaskRow> rows = new ArrayList<>();
		Set<String> seen = new LinkedHashSet<>();
		for (SupervisorScope.Work w : work) {
			Subtask s = w.subtask();
			if (s.getSubTaskStatus() == SubTaskStatus.CLOSED) continue;
			if (!seen.add(w.project().getId() + "/" + w.task().getId() + "/" + s.getId())) continue;
			rows.add(new SubtaskRow(s.getId(), name(s.getSubtaskName()), w.project().getProjectCode(),
					w.project().getBareName(), w.task().getId(), name(w.task().getTaskName())));
		}
		rows.sort(Comparator.comparing(SubtaskRow::projectName, byText).thenComparing(SubtaskRow::projectCode, byText)
				.thenComparing(SubtaskRow::taskName, byText).thenComparing(SubtaskRow::subtaskName, byText));

		Map<ProjectKey, Map<TaskKey, List<SubtaskRow>>> tree = new LinkedHashMap<>();
		Map<String, String> officeByCode = new LinkedHashMap<>();
		Set<Long> allowed = new LinkedHashSet<>();
		for (SubtaskRow r : rows) {
			tree.computeIfAbsent(new ProjectKey(r.projectCode(), r.projectName()), k -> new LinkedHashMap<>())
					.computeIfAbsent(new TaskKey(r.taskId(), r.taskName()), k -> new ArrayList<>()).add(r);
			allowed.add(r.subtaskId());
		}
		for (SupervisorScope.Work w : work) {
			Office o = w.task().officeOr(w.project());
			officeByCode.put(w.project().getProjectCode(), o == null ? "OTHER" : o.name());
		}

		// Downtime is shared by every project, so it is reported once, and only to those who see every office.
		if (everyOffice) {
			Map<TaskKey, List<SubtaskRow>> down = new LinkedHashMap<>();
			for (Project p : projects.findAll()) {
				for (Task t : p.getTasks()) {
					if (!CompanyActivity.isSharedDowntimeTask(t.getTaskName())) continue;
					TaskKey k = new TaskKey(t.getId(), name(t.getTaskName()));
					if (down.containsKey(k)) continue;
					List<SubtaskRow> list = new ArrayList<>();
					for (Subtask s : t.getSubtasks()) {
						if (s.getSubTaskStatus() == SubTaskStatus.CLOSED) continue;
						list.add(new SubtaskRow(s.getId(), name(s.getSubtaskName()), DOWNTIME_CODE, "Downtime (all projects)",
								t.getId(), k.name()));
						allowed.add(s.getId());
					}
					list.sort(Comparator.comparing(SubtaskRow::subtaskName, byText));
					down.put(k, list);
				}
			}
			if (!down.isEmpty()) {
				tree.put(new ProjectKey(DOWNTIME_CODE, "Downtime (all projects)"), down);
				officeByCode.put(DOWNTIME_CODE, "OTHER");
			}
		}
		List<SupervisorScope.Work> live = work.stream().filter(w -> w.subtask().getSubTaskStatus() != SubTaskStatus.CLOSED).toList();
		return new Layout(tree, officeByCode, allowed, label, live, everyOffice);
	}

	/** Keeps only the subtasks this person may report on. */
	public List<Long> allowedOnly(Authentication auth, List<Long> ids) {
		Set<Long> ok = layoutFor(auth).allowed();
		return ids == null ? List.of() : ids.stream().filter(ok::contains).distinct().toList();
	}

	/** The projects whose entries this person may see in a report; null means all of them. */
	public Set<Long> projectLimit(Authentication auth) {
		Layout layout = layoutFor(auth);
		return layout.everyOffice() ? null
				: layout.work().stream().map(w -> w.project().getId()).collect(java.util.stream.Collectors.toSet());
	}

	private static String name(String s) {
		return s == null ? "" : s.trim();
	}
}
