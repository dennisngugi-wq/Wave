package ddd.wave.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import ddd.wave.entity.CompletedUnit;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Project;
import ddd.wave.entity.ProjectAttachment;
import ddd.wave.entity.ProjectComment;
import ddd.wave.entity.ProjectForecast;
import ddd.wave.entity.ProjectInfo;
import ddd.wave.entity.ProjectRevenue;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Task;
import ddd.wave.repo.CompletedUnitRepository;
import ddd.wave.repo.ProjectAttachmentRepository;
import ddd.wave.repo.ProjectCommentRepository;
import ddd.wave.repo.ProjectForecastRepository;
import ddd.wave.repo.ProjectInfoRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.ProjectRevenueRepository;
import ddd.wave.repo.StatusChangeRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.service.StatusHistory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * One page per project, with tabs: info and tasks, pricing and productivity, revenue, wiki, reports, comments, people,
 * description, attachments and the monthly forecast. Admins see every project; a project manager only their own.
 */
@Controller
public class ProjectPageController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.WorkRights workRights;

	public record TaskRow(Long id, String name, boolean enabled, Integer sortOrder, LocalDate start, LocalDate end,
			String unit, Long volumeForecast, long volumeActual, Double hoursForecast, double hoursActual,
			String pct, int subtasks) {
	}

	public record Person(Long id, String staffId, String name, String email, boolean active, long subtasks, boolean wholeProject) {
	}

	private static final Set<String> TABS = Set.of("info", "pricing", "fixed", "invoices", "wiki", "comments", "people",
			"description", "attachments", "forecast", "targets", "units", "plan", "clone");

	private final ProjectRepository projects;
	private final TaskRepository tasks;
	private final SubtaskRepository subtasks;
	private final ProjectInfoRepository infos;
	private final ProjectCommentRepository comments;
	private final ProjectAttachmentRepository attachments;
	private final ProjectRevenueRepository revenues;
	private final ProjectForecastRepository forecasts;
	private final CompletedUnitRepository completed;
	private final StatusChangeRepository changes;
	private final StatusHistory history;
	private final JdbcTemplate jdbc;
	private final Path uploadRoot;
	private final ddd.wave.service.ApprovalService approvals;
	private final ddd.wave.repo.ProjectAssignmentRepository assignments;
	private final ddd.wave.repo.EmployeeRepository employees;

	public ProjectPageController(ddd.wave.service.ApprovalService approvals, ddd.wave.repo.ProjectAssignmentRepository assignments,
			ddd.wave.repo.EmployeeRepository employees, ProjectRepository projects, TaskRepository tasks, SubtaskRepository subtasks,
			ProjectInfoRepository infos, ProjectCommentRepository comments, ProjectAttachmentRepository attachments,
			ProjectRevenueRepository revenues, ProjectForecastRepository forecasts, CompletedUnitRepository completed,
			StatusChangeRepository changes, StatusHistory history, JdbcTemplate jdbc,
			@Value("${wave.uploads.dir:uploads}") String uploadDir) {
		this.approvals = approvals;
		this.assignments = assignments;
		this.employees = employees;
		this.projects = projects;
		this.tasks = tasks;
		this.subtasks = subtasks;
		this.infos = infos;
		this.comments = comments;
		this.attachments = attachments;
		this.revenues = revenues;
		this.forecasts = forecasts;
		this.completed = completed;
		this.changes = changes;
		this.history = history;
		this.jdbc = jdbc;
		this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
	}

	// ---- access ----

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeScope officeScope;

	private boolean admin(HttpServletRequest r) {
		return r.isUserInRole("ADMIN") || r.isUserInRole("SUPERADMIN");
	}

	/**
	 * Admins and solutions managers see every project; a project manager one they manage a task of; an office director
	 * their office's projects; a client their own company's.
	 */
	private boolean mayView(Project p, HttpServletRequest r, Principal who) {
		if (admin(r) || r.isUserInRole("SOLUTIONS")) return true;
		var narrowed = officeScope.narrowed(who.getName());
		if (narrowed != null && p.getOffice() != narrowed && p.getTasks().stream().noneMatch(t -> t.officeOr(p) == narrowed)) return false;
		if (r.isUserInRole("MANAGER") && p.getTasks().stream()
				.anyMatch(t -> t.getManagers().stream().anyMatch(m -> m.getUsername().equals(who.getName())))) return true;
		if (r.isUserInRole("MANAGER") && jdbc.queryForObject("select count(*) from project_lead l join `user` u on u.id = l.user_id "
				+ "where l.project_id = ? and l.kind = 'MANAGER' and u.username = ?", Integer.class, p.getId(), who.getName()) > 0) return true;
		if (r.isUserInRole("DIRECTOR")) {
			String office = jdbc.query("select office from `user` where username = ?", rs -> rs.next() ? rs.getString(1) : null, who.getName());
			return office == null || office.isEmpty() || (p.getOffice() != null && p.getOffice().name().equals(office));
		}
		if (r.isUserInRole("CLIENT")) {
			Long client = jdbc.query("select client_user_client_id from `user` where username = ?",
					rs -> rs.next() ? (Long) rs.getObject(1) : null, who.getName());
			return client != null && p.getClient() != null && client.equals(p.getClient().getId());
		}
		return false;
	}

	/** Admins edit; a project manager only when they hold the task-management role; everyone else reads. */
	private boolean mayEdit(Project p, HttpServletRequest r, Principal who) {
		var own = officeScope.limit(who.getName()); // other offices are read only
		if (own != null && p.getOffice() != own) return false;
		return admin(r) || (r.isUserInRole("PMTM") && r.isUserInRole("MANAGER") && mayView(p, r, who));
	}

	/** Projects the signed-in person may open, for the Projects list. */
	@GetMapping("/my-projects")
	@Transactional(readOnly = true)
	public String myProjects(@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
			Model model, HttpServletRequest request, Principal who) {
		String needle = q == null ? "" : q.trim().toLowerCase();
		List<Project> all = projects.findAll().stream().filter(p -> !p.isArchived())
				.filter(p -> mayView(p, request, who))
				.filter(p -> needle.isEmpty() || (p.getProjectName() + " " + p.getProjectCode() + " "
						+ (p.getClient() == null ? "" : p.getClient().getClientName())).toLowerCase().contains(needle))
				.sorted(Comparator.comparing(Project::getProjectName, String.CASE_INSENSITIVE_ORDER)).toList();
		final int size = 25;
		int pages = Math.max(1, (all.size() + size - 1) / size);
		int cur = Math.min(Math.max(page, 0), pages - 1);
		model.addAttribute("list", all.subList(cur * size, Math.min(all.size(), cur * size + size)));
		model.addAttribute("total", all.size());
		model.addAttribute("pageNo", cur);
		model.addAttribute("pages", pages);
		model.addAttribute("shownFrom", all.isEmpty() ? 0 : cur * size + 1);
		model.addAttribute("shownTo", Math.min(all.size(), cur * size + size));
		model.addAttribute("q", q == null ? "" : q.trim());
		return "my-projects";
	}

	@jakarta.persistence.PersistenceContext
	private jakarta.persistence.EntityManager em;

	private Project load(Long id, HttpServletRequest r, Principal who, boolean edit) {
		Project p = projects.findById(id).orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
				org.springframework.http.HttpStatus.NOT_FOUND));
		if (edit ? !mayEdit(p, r, who) : !mayView(p, r, who)) {
			throw new org.springframework.security.access.AccessDeniedException("Not your project");
		}
		return p;
	}

	private static String back(Long id, String tab) {
		return "redirect:/project-page/" + id + "?tab=" + (TABS.contains(tab) ? tab : "info");
	}

	private static void note(HttpSession s, String msg, boolean ok) {
		s.setAttribute("waveNotice", msg);
		s.setAttribute("waveNoticeType", ok ? "success" : "error");
	}

	// ---- the page ----

	@GetMapping("/project-page/{id}")
	@Transactional(readOnly = true)
	public String page(@PathVariable Long id, @RequestParam(defaultValue = "info") String tab,
			@RequestParam(required = false) String src, @RequestParam(required = false) Long sourceId,
			Model model,
			HttpServletRequest request, Principal who) {
		Project p = load(id, request, who, false);
		String t = TABS.contains(tab) ? tab : "info";
		ProjectInfo info = infos.findByProjectId(id).orElse(null);

		// Per-task actuals: entries logged against the task, plus units added by hand.
		Map<Long, long[]> actual = new LinkedHashMap<>();
		jdbc.query("select affected_task_id, coalesce(sum(units_completed),0), coalesce(sum(duration),0) from productivity"
				+ " where project_id = ? group by affected_task_id", rs -> {
					actual.put(rs.getLong(1), new long[] { rs.getLong(2), rs.getLong(3) });
				}, id);
		for (CompletedUnit c : completed.findByProjectId(id)) {
			actual.computeIfAbsent(c.getTaskId(), k -> new long[2])[0] += c.getUnits();
		}
		List<TaskRow> rows = new ArrayList<>();
		for (Task task : p.getTasks()) {
			long[] a = actual.getOrDefault(task.getId(), new long[2]);
			double hours = a[1] / 3_600_000_000_000.0;
			String unit = task.getSubtasks().stream().map(Subtask::getUnitType).filter(u -> u != null)
					.map(Enum::name).findFirst().orElse("-");
			String pct = "-";
			if (task.getVolumeForecast() != null && task.getVolumeForecast() > 0) {
				pct = String.format("%.2f%%", a[0] * 100.0 / task.getVolumeForecast());
			} else if (task.getHoursForecast() != null && task.getHoursForecast() > 0) {
				pct = String.format("%.2f%%", hours * 100.0 / task.getHoursForecast());
			}
			rows.add(new TaskRow(task.getId(), task.getTaskName(), task.isEnabled(), task.getSortOrder(),
					task.getStartDate(), task.getEndDate(), unit, task.getVolumeForecast(), a[0],
					task.getHoursForecast(), hours, pct, task.getSubtasks().size()));
		}
		rows.sort(Comparator.comparing((TaskRow r) -> r.sortOrder() == null ? Integer.MAX_VALUE : r.sortOrder())
				.thenComparing(TaskRow::name, String.CASE_INSENSITIVE_ORDER));

		Set<String> managers = new LinkedHashSet<>(), supervisors = new LinkedHashSet<>();
		Map<Long, Person> people = new LinkedHashMap<>();
		Map<Long, Long> perPerson = new LinkedHashMap<>();
		List<Subtask> allSubtasks = new ArrayList<>();
		for (Task task : p.getTasks()) {
			task.getManagers().forEach(m -> managers.add(m.getFullName()));
			for (Subtask s : task.getSubtasks()) {
				if (!allSubtasks.contains(s)) allSubtasks.add(s);
				s.getSupervisors().stream().filter(x -> !x.isArchived()).forEach(x -> supervisors.add(x.getFullName()));
				for (Employee e : s.getEmployees()) {
					if (e.isArchived()) continue;
					perPerson.merge(e.getId(), 1L, Long::sum);
					people.putIfAbsent(e.getId(), new Person(e.getId(), e.getUsername(), e.getFullName(), e.getEmail(),
							e.isActive(), 0, false));
				}
			}
		}
		// People assigned to the whole project (they may pick any of its tasks and subtasks).
		Set<Long> whole = new LinkedHashSet<>();
		for (var pa : assignments.findByProjectId(id)) {
			whole.add(pa.getEmployeeId());
			employees.findById(pa.getEmployeeId()).filter(e -> !e.isArchived()).ifPresent(e -> people.putIfAbsent(e.getId(),
					new Person(e.getId(), e.getUsername(), e.getFullName(), e.getEmail(), e.isActive(), 0, true)));
		}
		List<Person> operators = people.values().stream()
				.map(x -> new Person(x.id(), x.staffId(), x.name(), x.email(), x.active(), perPerson.getOrDefault(x.id(), 0L), whole.contains(x.id())))
				.sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER)).toList();

		List<ProjectRevenue> rev = revenues.findByProjectIdOrderByMonthDesc(id);
		BigDecimal fixed = sum(rev, "FIXED"), invoiced = sum(rev, "INVOICE");
		double totalHours = rows.stream().mapToDouble(TaskRow::hoursActual).sum();
		long totalUnits = rows.stream().mapToLong(TaskRow::volumeActual).sum();
		BigDecimal byUnit = info != null && info.getRatePerUnit() != null
				? info.getRatePerUnit().multiply(BigDecimal.valueOf(totalUnits)) : BigDecimal.ZERO;
		BigDecimal byHour = info != null && info.getRatePerHour() != null
				? info.getRatePerHour().multiply(BigDecimal.valueOf(totalHours)) : BigDecimal.ZERO;

		model.addAttribute("p", p);
		model.addAttribute("tab", t);
		model.addAttribute("info", info);
		model.addAttribute("canEdit", mayEdit(p, request, who));
		model.addAttribute("mayOrganise", workRights.mayOrganise());
		model.addAttribute("isAdmin", admin(request));
		model.addAttribute("rows", rows);
		model.addAttribute("managers", String.join(", ", managers));
		model.addAttribute("supervisors", String.join(", ", supervisors));
		model.addAttribute("operators", operators);
		model.addAttribute("subtaskList", allSubtasks);
		Map<Long, List<Subtask>> taskSubs = new LinkedHashMap<>();
		Set<Long> sharedTasks = new LinkedHashSet<>();
		for (Task task : p.getTasks()) {
			taskSubs.put(task.getId(), task.getSubtasks().stream().filter(x -> !"WITHDRAWN".equals(x.getApproval()))
					.sorted(Comparator.comparing(Subtask::getId)).toList());
			if (CompanyActivityGuard.shared(task)) sharedTasks.add(task.getId());
		}
		model.addAttribute("taskSubs", taskSubs);
		model.addAttribute("sharedTasks", sharedTasks);
		// A task can belong to many projects: deleting or editing it changes all of them, and the page must say so.
		Map<Long, Integer> inProjects = new LinkedHashMap<>();
		for (Task task : p.getTasks()) inProjects.put(task.getId(), task.getProjects().size());
		model.addAttribute("inProjects", inProjects);
		model.addAttribute("history", changes.findByProjectIdOrderByChangedAtDesc(id));
		model.addAttribute("commentList", comments.findByProjectIdOrderByCreatedAtDesc(id));
		model.addAttribute("files", attachments.findByProjectIdOrderByUploadedAtDesc(id));
		model.addAttribute("fixedList", rev.stream().filter(x -> "FIXED".equals(x.getKind())).toList());
		model.addAttribute("invoiceList", rev.stream().filter(x -> "INVOICE".equals(x.getKind())).toList());
		model.addAttribute("forecastList", forecasts.findByProjectIdOrderByMonthAsc(id));
		model.addAttribute("fixedTotal", fixed);
		model.addAttribute("invoicedTotal", invoiced);
		model.addAttribute("earnedByUnit", byUnit);
		model.addAttribute("earnedByHour", byHour);
		model.addAttribute("earnedTotal", byUnit.add(byHour).add(fixed));
		model.addAttribute("totalHours", totalHours);
		model.addAttribute("totalUnits", totalUnits);
		model.addAttribute("thisMonth", YearMonth.now().toString());
		if ("people".equals(t) && mayEdit(p, request, who)) {
			// Everyone who can be given this project: those on it first (ticked), then subtask-only people, then the rest.
			model.addAttribute("candidates", employees.findAll().stream()
					.filter(e -> !e.isArchived() && (e.isActive() || whole.contains(e.getId())))
					.map(e -> new Person(e.getId(), e.getUsername(), e.getFullName(), e.getEmail(), e.isActive(),
							perPerson.getOrDefault(e.getId(), 0L), whole.contains(e.getId())))
					.sorted(Comparator.comparing((Person x) -> !x.wholeProject()).thenComparing(x -> x.subtasks() == 0)
							.thenComparing(x -> String.valueOf(x.name()), String.CASE_INSENSITIVE_ORDER))
					.toList());
		}
		String needle = src == null ? "" : src.trim().toLowerCase();
		model.addAttribute("src", src == null ? "" : src.trim());
		if ("clone".equals(t) && !needle.isEmpty() && admin(request)) {
			List<Project> found = projects.findAll().stream().filter(x -> !x.getId().equals(id) && !x.isArchived())
					.filter(x -> (x.getProjectName() + " " + x.getProjectCode()).toLowerCase().contains(needle))
					.sorted(Comparator.comparing(Project::getProjectName, String.CASE_INSENSITIVE_ORDER)).limit(15).toList();
			model.addAttribute("sourceProjects", found);
			if (sourceId != null) {
				projects.findById(sourceId).filter(x -> !x.getId().equals(id)).ifPresent(sp -> {
					model.addAttribute("sourceProject", sp);
					model.addAttribute("sourceTasks", sp.getTasks().stream().filter(x -> !CompanyActivityGuard.shared(x))
							.sorted(Comparator.comparing(Task::getTaskName, String.CASE_INSENSITIVE_ORDER)).toList());
				});
			}
		} else if ("clone".equals(t) && sourceId != null && admin(request)) {
			projects.findById(sourceId).filter(x -> !x.getId().equals(id)).ifPresent(sp -> {
				model.addAttribute("sourceProject", sp);
				model.addAttribute("sourceTasks", sp.getTasks().stream().filter(x -> !CompanyActivityGuard.shared(x))
						.sorted(Comparator.comparing(Task::getTaskName, String.CASE_INSENSITIVE_ORDER)).toList());
			});
		}
		return "project-page";
	}

	private static BigDecimal sum(List<ProjectRevenue> l, String kind) {
		return l.stream().filter(x -> kind.equals(x.getKind())).map(ProjectRevenue::getAmount)
				.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/** The whole project as one Excel file, a sheet per section. For the people who may edit it. */
	@GetMapping("/project-page/{id}/export.xlsx")
	@Transactional(readOnly = true)
	public ResponseEntity<byte[]> export(@PathVariable Long id, HttpServletRequest rq, Principal who) throws IOException {
		Project p = load(id, rq, who, true);
		var model = new org.springframework.ui.ExtendedModelMap();
		page(id, "info", null, null, model, rq, who);
		List<ddd.wave.entity.Productivity> entries = em
				.createQuery("from Productivity e where e.projectId = :id order by e.date desc, e.startTime desc",
						ddd.wave.entity.Productivity.class)
				.setParameter("id", id).getResultList();
		String name = p.getProjectName().replaceAll("[^A-Za-z0-9]+", "-") + ".xlsx";
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
				.contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.body(ddd.wave.service.ProjectWorkbook.build(model, entries));
	}

	// ---- edits ----

	private ProjectInfo infoFor(Long projectId, Principal who) {
		return infos.findByProjectId(projectId).orElseGet(() -> {
			ProjectInfo i = new ProjectInfo();
			i.setProjectId(projectId);
			i.setCreatedBy(who.getName());
			i.setCreatedAt(LocalDateTime.now());
			return i;
		});
	}

	private static LocalDate date(String s) {
		try {
			return s == null || s.isBlank() ? null : LocalDate.parse(s.trim());
		} catch (java.time.format.DateTimeParseException e) {
			return null;
		}
	}

	private static BigDecimal money(String s) {
		try {
			if (s == null || s.isBlank()) return null;
			BigDecimal v = new BigDecimal(s.trim());
			return v.signum() < 0 || v.compareTo(new BigDecimal("1000000000000")) > 0 ? null : v;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static String clean(String s, int max) {
		String t = s == null ? "" : s.trim();
		return t.length() > max ? t.substring(0, max) : t;
	}

	@PostMapping("/project-page/{id}/dates")
	@Transactional
	public String dates(@PathVariable Long id, @RequestParam(required = false) String startDate,
			@RequestParam(required = false) String endDate, HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		LocalDate a = date(startDate), b = date(endDate);
		if (a != null && b != null && b.isBefore(a)) {
			note(s, "The end date cannot be before the start date.", false);
			return back(id, "info");
		}
		ProjectInfo i = infoFor(id, who);
		i.setStartDate(a);
		i.setEndDate(b);
		infos.save(i);
		note(s, "Project dates saved.", true);
		return back(id, "info");
	}

	@PostMapping("/project-page/{id}/description")
	@Transactional
	public String description(@PathVariable Long id, @RequestParam String description, HttpServletRequest rq,
			Principal who, HttpSession s) {
		Project p = load(id, rq, who, true);
		p.setDescription(clean(description, 1000));
		projects.save(p);
		note(s, "Description saved.", true);
		return back(id, "description");
	}

	@PostMapping("/project-page/{id}/wiki")
	@Transactional
	public String wiki(@PathVariable Long id, @RequestParam String wiki, HttpServletRequest rq, Principal who,
			HttpSession s) {
		load(id, rq, who, true);
		ProjectInfo i = infoFor(id, who);
		i.setWiki(clean(wiki, 20000));
		infos.save(i);
		note(s, "Wiki saved.", true);
		return back(id, "wiki");
	}

	@PostMapping("/project-page/{id}/pricing")
	@Transactional
	public String pricing(@PathVariable Long id, @RequestParam(required = false) String pricingModel,
			@RequestParam(required = false) String ratePerUnit, @RequestParam(required = false) String ratePerHour,
			@RequestParam(required = false) String currency, HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		BigDecimal u = money(ratePerUnit), h = money(ratePerHour);
		if ((ratePerUnit != null && !ratePerUnit.isBlank() && u == null)
				|| (ratePerHour != null && !ratePerHour.isBlank() && h == null)) {
			note(s, "Rates must be numbers of zero or more.", false);
			return back(id, "pricing");
		}
		ProjectInfo i = infoFor(id, who);
		i.setPricingModel(clean(pricingModel, 40));
		i.setRatePerUnit(u);
		i.setRatePerHour(h);
		i.setCurrency(clean(currency, 8).toUpperCase());
		infos.save(i);
		note(s, "Pricing saved.", true);
		return back(id, "pricing");
	}

	@PostMapping("/project-page/{id}/task/{taskId}/enabled")
	@Transactional
	public String toggleTask(@PathVariable Long id, @PathVariable Long taskId,
			@RequestParam(required = false) String reason, HttpServletRequest rq, Principal who, HttpSession s) {
		Project p = load(id, rq, who, true);
		Task t = p.getTasks().stream().filter(x -> x.getId().equals(taskId)).findFirst().orElse(null);
		if (t == null) return back(id, "info");
		if (t.isEnabled() && !StatusHistory.validReason(reason)) {
			note(s, "Say why you are disabling " + t.getTaskName() + " (at least 5 characters). It stays on record.", false);
			return back(id, "info");
		}
		t.setEnabled(!t.isEnabled());
		tasks.save(t);
		history.record("TASK", t.getId(), id, t.getTaskName(), t.isEnabled(), who.getName(), reason);
		note(s, t.getTaskName() + (t.isEnabled() ? " is enabled." : " is disabled. Nobody can log work on it."), true);
		return back(id, "info");
	}

	@PostMapping("/project-page/{id}/task/{taskId}/plan")
	@Transactional
	public String plan(@PathVariable Long id, @PathVariable Long taskId, @RequestParam(required = false) Integer sortOrder,
			@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
			@RequestParam(required = false) Long volumeForecast, @RequestParam(required = false) Double hoursForecast,
			HttpServletRequest rq, Principal who, HttpSession s) {
		Project p = load(id, rq, who, true);
		Task t = p.getTasks().stream().filter(x -> x.getId().equals(taskId)).findFirst().orElse(null);
		if (t == null) return back(id, "plan");
		LocalDate a = date(startDate), b = date(endDate);
		if ((a != null && b != null && b.isBefore(a)) || (volumeForecast != null && volumeForecast < 0)
				|| (hoursForecast != null && (hoursForecast < 0 || hoursForecast.isNaN() || hoursForecast.isInfinite()))
				|| (sortOrder != null && (sortOrder < 0 || sortOrder > 100000))) {
			note(s, "Check the plan for " + t.getTaskName() + ": the end date is before the start, or a number is negative.", false);
			return back(id, "plan");
		}
		t.setSortOrder(sortOrder);
		t.setStartDate(a);
		t.setEndDate(b);
		t.setVolumeForecast(volumeForecast);
		t.setHoursForecast(hoursForecast);
		tasks.save(t);
		note(s, "Plan saved for " + t.getTaskName() + ".", true);
		return back(id, "plan");
	}

	@PostMapping("/project-page/{id}/comments")
	@Transactional
	public String comment(@PathVariable Long id, @RequestParam String body, HttpServletRequest rq, Principal who,
			HttpSession s) {
		load(id, rq, who, true);
		String text = clean(body, 2000);
		if (text.isEmpty()) {
			note(s, "Write a comment first.", false);
			return back(id, "comments");
		}
		ProjectComment c = new ProjectComment();
		c.setProjectId(id);
		c.setAuthor(who.getName());
		c.setBody(text);
		c.setCreatedAt(LocalDateTime.now());
		comments.save(c);
		return back(id, "comments");
	}

	@PostMapping("/project-page/{id}/comments/{cid}/delete")
	@Transactional
	public String deleteComment(@PathVariable Long id, @PathVariable Long cid, HttpServletRequest rq, Principal who) {
		load(id, rq, who, true);
		comments.findById(cid).filter(c -> id.equals(c.getProjectId())
				&& (admin(rq) || who.getName().equals(c.getAuthor()))).ifPresent(comments::delete);
		return back(id, "comments");
	}

	@PostMapping("/project-page/{id}/revenue")
	@Transactional
	public String addRevenue(@PathVariable Long id, @RequestParam String kind, @RequestParam String label,
			@RequestParam String month, @RequestParam String amount, @RequestParam(required = false) Long rid,
			HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		String k = "INVOICE".equals(kind) ? "INVOICE" : "FIXED";
		String tab = "INVOICE".equals(k) ? "invoices" : "fixed";
		BigDecimal a = money(amount);
		LocalDate m = month == null || month.isBlank() ? null : date(month + "-01");
		if (a == null || m == null) {
			note(s, "Pick a month and enter an amount of zero or more.", false);
			return back(id, tab);
		}
		ProjectRevenue r = rid == null ? new ProjectRevenue()
				: revenues.findById(rid).filter(x -> id.equals(x.getProjectId()) && k.equals(x.getKind())).orElse(null);
		if (r == null) {
			note(s, "That line no longer exists.", false);
			return back(id, tab);
		}
		r.setProjectId(id);
		r.setKind(k);
		r.setLabel(clean(label, 200));
		r.setMonth(m);
		r.setAmount(a);
		r.setAddedBy(who.getName());
		r.setAddedAt(LocalDateTime.now());
		revenues.save(r);
		note(s, "Saved.", true);
		return back(id, tab);
	}

	@PostMapping("/project-page/{id}/revenue/{rid}/delete")
	@Transactional
	public String deleteRevenue(@PathVariable Long id, @PathVariable Long rid, HttpServletRequest rq, Principal who) {
		load(id, rq, who, true);
		String[] tab = { "fixed" };
		revenues.findById(rid).filter(r -> id.equals(r.getProjectId())).ifPresent(r -> {
			tab[0] = "INVOICE".equals(r.getKind()) ? "invoices" : "fixed";
			revenues.delete(r);
		});
		return back(id, tab[0]);
	}

	@PostMapping("/project-page/{id}/forecast")
	@Transactional
	public String addForecast(@PathVariable Long id, @RequestParam String month, @RequestParam(required = false) String hours,
			@RequestParam(required = false) String volume, @RequestParam(required = false) String revenue,
			HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		LocalDate m = month == null || month.isBlank() ? null : date(month + "-01");
		BigDecimal h = money(hours), v = money(volume), r = money(revenue);
		boolean bad = (hours != null && !hours.isBlank() && h == null) || (volume != null && !volume.isBlank() && v == null)
				|| (revenue != null && !revenue.isBlank() && r == null);
		if (m == null || bad) {
			note(s, "Pick a month; hours, volume and revenue must be numbers of zero or more.", false);
			return back(id, "forecast");
		}
		ProjectForecast f = forecasts.findByProjectIdOrderByMonthAsc(id).stream().filter(x -> m.equals(x.getMonth()))
				.findFirst().orElseGet(ProjectForecast::new);
		f.setProjectId(id);
		f.setMonth(m);
		f.setHours(h);
		f.setVolume(v);
		f.setRevenue(r);
		forecasts.save(f);
		note(s, "Forecast saved for " + YearMonth.from(m) + ".", true);
		return back(id, "forecast");
	}

	@PostMapping("/project-page/{id}/forecast/{fid}/delete")
	@Transactional
	public String deleteForecast(@PathVariable Long id, @PathVariable Long fid, HttpServletRequest rq, Principal who) {
		load(id, rq, who, true);
		forecasts.findById(fid).filter(f -> id.equals(f.getProjectId())).ifPresent(forecasts::delete);
		return back(id, "forecast");
	}

	@PostMapping("/project-page/{id}/units")
	@Transactional
	public String addUnits(@PathVariable Long id, @RequestParam Long taskId, @RequestParam long units,
			@RequestParam(required = false) String day, @RequestParam(required = false) String note,
			HttpServletRequest rq, Principal who, HttpSession s) {
		Project p = load(id, rq, who, true);
		Task t = p.getTasks().stream().filter(x -> x.getId().equals(taskId)).findFirst().orElse(null);
		LocalDate d = day == null || day.isBlank() ? LocalDate.now() : date(day);
		if (t == null || units <= 0 || units > 100_000_000L || d == null) {
			note(s, "Pick a task, a date, and a number of units above zero.", false);
			return back(id, "units");
		}
		CompletedUnit c = new CompletedUnit();
		c.setProjectId(id);
		c.setTaskId(taskId);
		c.setDay(d);
		c.setUnits(units);
		c.setNote(clean(note, 300));
		c.setAddedBy(who.getName());
		completed.save(c);
		note(s, units + " completed units added to " + t.getTaskName() + ".", true);
		return back(id, "units");
	}

	@PostMapping("/project-page/{id}/targets")
	@Transactional
	public String targets(@PathVariable Long id, @RequestParam Map<String, String> form, HttpServletRequest rq,
			Principal who, HttpSession s) {
		Project p = load(id, rq, who, true);
		int changed = 0;
		Set<Long> mine = new LinkedHashSet<>();
		p.getTasks().forEach(t -> t.getSubtasks().forEach(x -> mine.add(x.getId())));
		for (Map.Entry<String, String> e : form.entrySet()) {
			if (!e.getKey().startsWith("target_")) continue;
			try {
				Long sid = Long.valueOf(e.getKey().substring(7));
				int v = Integer.parseInt(e.getValue().trim());
				if (!mine.contains(sid) || v < 0 || v > 100000) continue;
				Subtask st = subtasks.findById(sid).orElse(null);
				if (st != null && st.getTargetProductivity() != v) {
					st.setTargetProductivity(v);
					subtasks.save(st);
					changed++;
				}
			} catch (NumberFormatException ignored) {
				// a blank or non-numeric box is left as it was
			}
		}
		note(s, changed == 0 ? "No targets changed." : changed + " target(s) updated.", true);
		return back(id, "targets");
	}

	// ---- attachments ----

	@PostMapping("/project-page/{id}/attachments")
	@Transactional
	public String upload(@PathVariable Long id, @RequestParam("file") MultipartFile file, HttpServletRequest rq,
			Principal who, HttpSession s) throws IOException {
		load(id, rq, who, true);
		if (file == null || file.isEmpty()) {
			note(s, "Choose a file to attach.", false);
			return back(id, "attachments");
		}
		String shown = Paths.get(file.getOriginalFilename() == null ? "file" : file.getOriginalFilename()).getFileName()
				.toString().replaceAll("[\\r\\n\"\\\\/]", "_");
		if (shown.length() > 200) shown = shown.substring(shown.length() - 200);
		Path dir = uploadRoot.resolve("project-" + id);
		Files.createDirectories(dir);
		String stored = UUID.randomUUID().toString().replace("-", "");
		Files.copy(file.getInputStream(), dir.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
		ProjectAttachment a = new ProjectAttachment();
		a.setProjectId(id);
		a.setFileName(shown);
		a.setStoredName(stored);
		a.setSizeBytes(file.getSize());
		a.setUploadedBy(who.getName());
		a.setUploadedAt(LocalDateTime.now());
		attachments.save(a);
		note(s, shown + " attached.", true);
		return back(id, "attachments");
	}

	@GetMapping("/project-page/{id}/attachments/{aid}")
	public ResponseEntity<Resource> download(@PathVariable Long id, @PathVariable Long aid, HttpServletRequest rq,
			Principal who) {
		load(id, rq, who, false);
		ProjectAttachment a = attachments.findById(aid).filter(x -> id.equals(x.getProjectId())).orElse(null);
		if (a == null) return ResponseEntity.notFound().build();
		Path f = uploadRoot.resolve("project-" + id).resolve(a.getStoredName()).normalize();
		if (!f.startsWith(uploadRoot) || !Files.isRegularFile(f)) return ResponseEntity.notFound().build();
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(a.getFileName(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
				.contentType(MediaType.APPLICATION_OCTET_STREAM).body(new FileSystemResource(f));
	}

	@PostMapping("/project-page/{id}/attachments/{aid}/delete")
	@Transactional
	public String deleteAttachment(@PathVariable Long id, @PathVariable Long aid, HttpServletRequest rq, Principal who)
			throws IOException {
		load(id, rq, who, true);
		ProjectAttachment a = attachments.findById(aid).filter(x -> id.equals(x.getProjectId())).orElse(null);
		if (a != null) {
			Path f = uploadRoot.resolve("project-" + id).resolve(a.getStoredName()).normalize();
			if (f.startsWith(uploadRoot)) Files.deleteIfExists(f);
			attachments.delete(a);
		}
		return back(id, "attachments");
	}

	/** The shared downtime tasks (leave, public holiday...) are in every project already and are not copied. */
	private static final class CompanyActivityGuard {
		static boolean shared(Task t) {
			return ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName());
		}
	}

	// ---- clone tasks (with their subtasks) from another project ----

	@PostMapping("/project-page/{id}/clone")
	@Transactional
	public String cloneTasks(@PathVariable Long id, @RequestParam Long sourceId,
			@RequestParam(required = false) List<Long> taskIds, HttpServletRequest rq, Principal who, HttpSession s) {
		Project target = load(id, rq, who, true);
		if (!admin(rq)) {
			note(s, "Only an admin can copy tasks between projects.", false);
			return back(id, "clone");
		}
		Project source = projects.findById(sourceId).orElse(null);
		if (source == null || source.getId().equals(id) || taskIds == null || taskIds.isEmpty()) {
			note(s, "Pick a project to copy from and at least one task.", false);
			return back(id, "clone");
		}
		Set<String> have = new LinkedHashSet<>();
		target.getTasks().forEach(t -> have.add(t.getTaskName().trim().toLowerCase()));
		int copied = 0, skipped = 0, subs = 0;
		boolean pending = false;
		for (Task from : new ArrayList<>(source.getTasks())) {
			if (!taskIds.contains(from.getId()) || CompanyActivityGuard.shared(from)) continue;
			if (!have.add(from.getTaskName().trim().toLowerCase())) {
				skipped++;
				continue;
			}
			Task t = new Task();
			t.setTaskName(from.getTaskName());
			t.setOffice(from.getOffice());
			t.setVolumeForecast(null);
			t = tasks.save(t);
			t.getProjects().add(target);
			target.getTasks().add(t);
			for (ddd.wave.entity.ProjectManager pm : from.getManagers()) {
				t.getManagers().add(pm);
				pm.getTasks().add(t);
			}
			tasks.save(t);
			var tr = approvals.submitTask(t, target, who.getName());
			pending |= tr.pending();
			for (Subtask fs : new ArrayList<>(from.getSubtasks())) {
				Subtask n = new Subtask();
				n.setSubtaskName(fs.getSubtaskName());
				n.setUnitType(fs.getUnitType());
				n.setOffice(fs.getOffice());
				n.setTargetProductivity(fs.getTargetProductivity());
				n.setUpperBoundProductivity(fs.getUpperBoundProductivity());
				n.setTargetLevel(fs.getTargetLevel());
				n.setIsTargetsManaged(fs.isTargetsManaged());
				n.setSubTaskStatus(ddd.wave.util.SubTaskStatus.OPEN);
				n = subtasks.save(n);
				n.getTasks().add(t);
				t.getSubtasks().add(n);
				for (ddd.wave.entity.Supervisor sv : fs.getSupervisors()) {
					n.getSupervisors().add(sv);
					sv.getSubtasks().add(n);
				}
				subtasks.save(n);
				approvals.submitSubtask(n, t, who.getName());
				subs++;
			}
			tasks.save(t);
			copied++;
		}
		projects.save(target);
		note(s, copied + " task(s) and " + subs + " subtask(s) copied into this project"
				+ (skipped > 0 ? "; " + skipped + " skipped because the project already has a task with that name" : "")
				+ (pending ? ". Some wait for approval before people can use them" : "")
				+ ". People are not copied: assign them to the new subtasks.", true);
		return back(id, "clone");
	}

	// ---- assign people to the whole project ----

	@PostMapping("/project-page/{id}/people/add")
	@Transactional
	public String addPeople(@PathVariable Long id, @RequestParam(required = false) List<Long> employeeIds,
			HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		if (employeeIds == null || employeeIds.isEmpty()) {
			note(s, "Tick at least one person to assign.", false);
			return back(id, "people");
		}
		int added = 0;
		for (Long eid : new LinkedHashSet<>(employeeIds)) {
			var e = employees.findById(eid).orElse(null);
			if (e == null || e.isArchived() || !e.isActive() || assignments.existsByProjectIdAndEmployeeId(id, eid)) continue;
			var a = new ddd.wave.entity.ProjectAssignment();
			a.setProjectId(id);
			a.setEmployeeId(eid);
			a.setAssignedBy(who.getName());
			a.setAssignedAt(LocalDateTime.now());
			assignments.save(a);
			added++;
		}
		note(s, added == 0 ? "They were already assigned to this project."
				: added + (added == 1 ? " person is" : " people are") + " now assigned to the whole project. They can pick any of its tasks and subtasks.", true);
		return back(id, "people");
	}

	@PostMapping("/project-page/{id}/people/{eid}/remove")
	@Transactional
	public String removePerson(@PathVariable Long id, @PathVariable Long eid, HttpServletRequest rq, Principal who,
			HttpSession s) {
		load(id, rq, who, true);
		assignments.deleteByProjectIdAndEmployeeId(id, eid);
		note(s, "Removed from the project. Subtasks they were given one by one are not touched.", true);
		return back(id, "people");
	}

	/** The picker sends everyone left ticked: new ticks are added, and people unticked come off the project. */
	@PostMapping("/project-page/{id}/people/set")
	@Transactional
	public String setPeople(@PathVariable Long id, @RequestParam(required = false) List<Long> employeeIds,
			@RequestParam(required = false) List<Long> wasAssigned, HttpServletRequest rq, Principal who, HttpSession s) {
		load(id, rq, who, true);
		Set<Long> ticked = employeeIds == null ? Set.of() : new LinkedHashSet<>(employeeIds);
		int added = 0, removed = 0;
		for (Long eid : ticked) {
			var e = employees.findById(eid).orElse(null);
			if (e == null || e.isArchived() || !e.isActive() || assignments.existsByProjectIdAndEmployeeId(id, eid)) continue;
			var a = new ddd.wave.entity.ProjectAssignment();
			a.setProjectId(id);
			a.setEmployeeId(eid);
			a.setAssignedBy(who.getName());
			a.setAssignedAt(LocalDateTime.now());
			assignments.save(a);
			added++;
		}
		// Only people the page showed as assigned can be taken off, so someone assigned meanwhile is left alone.
		for (Long eid : wasAssigned == null ? List.<Long>of() : wasAssigned) {
			if (ticked.contains(eid) || !assignments.existsByProjectIdAndEmployeeId(id, eid)) continue;
			assignments.deleteByProjectIdAndEmployeeId(id, eid);
			removed++;
		}
		note(s, added + removed == 0 ? "Nothing changed." : "Saved: " + added + " added, " + removed + " removed.", true);
		return back(id, "people");
	}
}
