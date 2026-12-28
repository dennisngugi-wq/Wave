package ddd.wave.controller;

import java.security.Principal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.entity.Employee;
import ddd.wave.entity.LiveSession;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.LiveSessionRepository;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.service.ProductivityLogView;
import jakarta.servlet.http.HttpServletRequest;

/** Who is working on which project and since when, and what was recorded on any day. */
@Controller
public class TeamActivityController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SupervisorScope supervisorScope;
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeScope officeScope;


	/** The browser reports every minute; after this long the timer is shown as out of contact. */
	private static final long QUIET_MS = Duration.ofMinutes(5).toMillis();
	private static final long GONE_MS = Duration.ofHours(18).toMillis();

	@org.springframework.beans.factory.annotation.Value("${wave.lunch-limit-minutes:60}")
	private int lunchLimit;
	@org.springframework.beans.factory.annotation.Value("${wave.break-limit-minutes:15}")
	private int breakLimit;

	private final LiveSessionRepository live;
	private final EmployeeRepository employees;
	private final ProjectRepository projects;
	private final SubtaskRepository subtasks;
	private final ProductivityRepository entries;

	public TeamActivityController(LiveSessionRepository live, EmployeeRepository employees, ProjectRepository projects,
			SubtaskRepository subtasks, ProductivityRepository entries) {
		this.live = live;
		this.employees = employees;
		this.projects = projects;
		this.subtasks = subtasks;
		this.entries = entries;
	}

	/** Called by the employee's browser while a timer runs; without a start time it means "stopped". */
	@PostMapping("/employee/live")
	public ResponseEntity<Void> report(Principal principal, @RequestParam(required = false) Long startedAt,
			@RequestParam(required = false) Long projectId, @RequestParam(required = false) Long subtaskId,
			@RequestParam(required = false) Long breakSince, @RequestParam(required = false) Long taskId,
			@RequestParam(required = false) String breaks, @RequestParam(required = false) Boolean lunch) {
		Employee employee = employees.findByUsername(principal.getName());
		if (employee == null) return ResponseEntity.noContent().build();
		try {
		if (startedAt == null) {
			if (live.existsById(employee.getId())) live.deleteById(employee.getId());
		} else {
			LiveSession s = live.findById(employee.getId()).orElseGet(LiveSession::new);
			s.setEmployeeId(employee.getId());
			s.setStartedAt(startedAt);
			s.setProjectId(projectId);
			s.setSubtaskId(subtaskId);
			s.setTaskId(taskId);
			s.setBreaks(breaks != null && breaks.matches("[0-9,L-]{0,2000}") ? breaks : null);
			s.setBreakSince(breakSince);
			s.setLunch(breakSince != null && Boolean.TRUE.equals(lunch));
			s.setLastSeen(System.currentTimeMillis());
			live.save(s);
		}
		} catch (org.springframework.dao.OptimisticLockingFailureException | org.springframework.dao.DataIntegrityViolationException e) {
			// Two pings, or a ping and End day, at the same moment: the next ping puts it right.
		}
		return ResponseEntity.noContent().build();
	}

	public record Now(String staffId, String name, String project, String task, String subtask, long startedAt,
			Long breakSince, boolean lunch, long lastSeen, boolean quiet, String worked, long units, Integer percent) {
	}

	public record Done(String staffId, String name, String project, String task, String subtask, String start,
			String end, boolean nextDay, String breaks, String worked, int units, String rate, int target,
			Integer percent, String type, String office) {
	}

	@GetMapping("/supervisor/team-activity")
	public String activity(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
			Principal principal, HttpServletRequest request, Model model) {
		LocalDate day = date == null ? LocalDate.now() : date;
		// Supervisors see the people on their own subtasks; admins and project managers see everyone.
		var own = officeScope.narrowed(principal.getName());
		boolean all = request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN")
				|| (request.isUserInRole("MANAGER") && own == null);
		List<Subtask> mySubtasks = all ? List.of() : supervisorScope.subtasksOf(principal.getName());
		List<Employee> team = all ? employees.findAll()
				: mySubtasks.stream().flatMap(s -> s.getEmployees().stream()).distinct().toList();
		Map<Long, Employee> byId = team.stream().filter(e -> !e.isArchived() && ddd.wave.service.OfficeScope.within(own, e))
				.collect(Collectors.toMap(Employee::getId, e -> e, (a, b) -> a, java.util.HashMap::new));
		// Someone timing one of these subtasks belongs here too, even when they are not (yet) assigned to it.
		if (!all) {
			Set<Long> mine = mySubtasks.stream().map(Subtask::getId).collect(Collectors.toSet());
			for (LiveSession s : live.findAll()) {
				if (s.getSubtaskId() != null && mine.contains(s.getSubtaskId()) && !byId.containsKey(s.getEmployeeId()))
					employees.findById(s.getEmployeeId()).filter(e -> !e.isArchived() && ddd.wave.service.OfficeScope.within(own, e)).ifPresent(e -> byId.put(e.getId(), e));
			}
		}

		long now = System.currentTimeMillis();
		// What each person has already saved today, shown beside their running timer.
		Map<Long, List<Productivity>> today = entries.findByDateOrderByStartTimeAsc(LocalDate.now()).stream()
				.collect(Collectors.groupingBy(p -> p.getEmployee().getId()));

		List<Now> working = new ArrayList<>();
		for (LiveSession s : live.findAll()) {
			Employee e = byId.get(s.getEmployeeId());
			if (e == null || now - s.getLastSeen() > GONE_MS) continue;
			Subtask sub = s.getSubtaskId() == null ? null : subtasks.findById(s.getSubtaskId()).orElse(null);
			String project = s.getProjectId() == null ? "Not chosen yet"
					: projects.findById(s.getProjectId()).map(p -> p.getProjectName()).orElse("-");
			List<Productivity> saved = today.getOrDefault(e.getId(), List.of());
			working.add(new Now(e.getUsername(), e.getFullName(), project, sub == null ? "-" : first(sub.getTaskNames()),
					sub == null ? "-" : sub.getSubtaskName(), s.getStartedAt(), s.getBreakSince(), s.isLunch(), s.getLastSeen(),
					now - s.getLastSeen() > QUIET_MS, ProductivityLogView.hm(ProductivityLogView.workedMinutes(saved)),
					saved.stream().mapToLong(Productivity::getUnitsCompleted).sum(), percentOfTarget(saved)));
		}
		working.sort(Comparator.comparing(Now::name, String.CASE_INSENSITIVE_ORDER));

		Set<String> busy = working.stream().map(Now::staffId).collect(Collectors.toSet());
		List<String> idle = byId.values().stream().filter(e -> e.isActive() && !busy.contains(e.getUsername()))
				.map(Employee::getFullName).sorted(String.CASE_INSENSITIVE_ORDER).toList();

		List<Done> done = entries.findByDateOrderByStartTimeAsc(day).stream()
				.filter(p -> byId.containsKey(p.getEmployee().getId())).map(TeamActivityController::row).toList();

		model.addAttribute("working", working);
		model.addAttribute("lunchLimit", lunchLimit);
		model.addAttribute("breakLimit", breakLimit);
		model.addAttribute("idle", idle);
		model.addAttribute("done", done);
		model.addAttribute("date", day);
		return "team-activity";
	}

	private static Done row(Productivity p) {
		long m = p.workedMinutes();
		int target = p.getSubtask().isMeasured(p.getUnitsCompleted()) ? p.getSubtask().getTargetProductivity() : 0; // leave/downtime: no target
		return new Done(p.getEmployee().getUsername(), p.getEmployee().getFullName(), p.getProjectName(),
				first(p.getSubtask().getTaskNames()), p.getSubtask().getSubtaskName(), p.getStartTime().toString(),
				p.getEndTime().toString(), p.getEndTime().isBefore(p.getStartTime()),
				p.getBreaksShown().isEmpty() ? "-" : p.getBreaksShown(), (m / 60) + "h " + String.format("%02d", m % 60) + "m",
				p.getUnitsCompleted(), m == 0 ? "-" : String.format("%.2f", p.getUnitsCompleted() * 60.0 / m), target,
				percentOfTarget(List.of(p)), p.getEntryType().isEmpty() ? "-" : p.getEntryType(), office(p));
	}

	private static String office(Productivity p) {
		String offices = p.getSubtask().getTasks().stream().flatMap(t -> t.getProjects().stream())
				.filter(pr -> pr.getProjectName().equals(p.getProjectName()) && pr.getOffice() != null)
				.map(pr -> pr.getOffice().name()).distinct().sorted().collect(java.util.stream.Collectors.joining("/"));
		return offices.isEmpty() ? "-" : offices;
	}

	/** Units done as a share of what the targets expected for the hours worked; null when there is nothing to judge. */
	private static Integer percentOfTarget(List<Productivity> rows) {
		double expected = 0;
		long units = 0;
		for (Productivity p : rows) {
			if (!p.getSubtask().isMeasured(p.getUnitsCompleted()) || p.getSubtask().getTargetProductivity() <= 0) continue;
			expected += p.getSubtask().getTargetProductivity() * p.workedMinutes() / 60.0;
			units += p.getUnitsCompleted();
		}
		return expected == 0 ? null : (int) Math.round(units * 100 / expected);
	}

	private static String first(List<String> names) {
		return names == null || names.isEmpty() ? "-" : names.get(0);
	}
}
