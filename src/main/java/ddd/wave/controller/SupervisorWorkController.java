package ddd.wave.controller;

import java.security.Principal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.Role;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.Supervisor;
import ddd.wave.repo.ProductivityRepository;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.SupervisorRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.SupervisorScope;
import ddd.wave.service.SupervisorScope.Work;
import ddd.wave.util.Office;

/**
 * A supervisor's work in one table (My Subtasks), and the office supervisor's project supervisors. Office supervisors
 * are set by an admin (/admin/office-supervisors).
 */
@Controller
public class SupervisorWorkController {

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.AccountEmails accounts;


	private final SupervisorScope scope;
	private final ProductivityRepository productivity;
	private final SupervisorRepository supervisors;
	private final SubtaskRepository subtasks;
	private final UserRepository users;
	private final RoleRepository roles;
	private final BCryptPasswordEncoder encoder;
	private final org.springframework.jdbc.core.JdbcTemplate jdbc;
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.ReportScope reportScope;

	public SupervisorWorkController(SupervisorScope scope, ProductivityRepository productivity,
			SupervisorRepository supervisors, SubtaskRepository subtasks, UserRepository users, RoleRepository roles,
			BCryptPasswordEncoder encoder, org.springframework.jdbc.core.JdbcTemplate jdbc) {
		this.scope = scope;
		this.productivity = productivity;
		this.supervisors = supervisors;
		this.subtasks = subtasks;
		this.users = users;
		this.roles = roles;
		this.encoder = encoder;
		this.jdbc = jdbc;
	}

	public record Row(Long subtaskId, String project, String office, String task, String subtask, String unit,
			int target, long people, String supervisors, long entries, String worked, long units, String perHour,
			boolean open) {
	}

	// ---- My Subtasks ----

	@GetMapping("/supervisor/my-subtasks")
	@Transactional(readOnly = true)
	public String mySubtasks(@RequestParam(required = false) String range, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, Principal principal, Model model) {
		Supervisor me = scope.find(principal.getName());
		if (me == null) return "redirect:/dashboard";
		String r = range == null ? "month" : range;
		LocalDate today = LocalDate.now();
		LocalDate from = switch (r) {
		case "today" -> today;
		case "week" -> today.with(DayOfWeek.MONDAY);
		case "all" -> LocalDate.of(2000, 1, 1);
		default -> today.withDayOfMonth(1);
		};
		Map<String, long[]> totals = new HashMap<>();
		for (Object[] t : productivity.totalsByProjectAndSubtask(from, today)) {
			totals.put(t[0] + "/" + t[1], new long[] { ((Number) t[2]).longValue(), ((Number) t[3]).longValue(),
					((Number) t[4]).longValue() });
		}
		List<Row> rows = new ArrayList<>();
		for (Work w : scope.workOf(principal.getName())) {
			Subtask s = w.subtask();
			long[] t = totals.getOrDefault(w.project().getId() + "/" + s.getId(), new long[3]);
			long minutes = t[1] / 60_000_000_000L;
			rows.add(new Row(s.getId(), ddd.wave.config.CompanyActivity.projectLabel(w.project()),
					w.project().getOffice() == null ? "" : w.project().getOffice().name(), w.task().getTaskName(),
					s.getSubtaskName() == null ? "" : s.getSubtaskName().trim(),
					s.getUnitType() == null ? "" : s.getUnitType().name(), s.getTargetProductivity(),
					s.getEmployees().stream().filter(e -> e.isActive() && !e.isArchived()).count(),
					shortList(s.getSupervisors().stream().filter(x -> !x.isArchived()).map(x -> x.getFullName())
							.sorted(String.CASE_INSENSITIVE_ORDER).toList()),
					t[0], minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m", t[2],
					minutes == 0 ? "-" : String.format("%.1f", t[2] * 60.0 / minutes),
					s.getSubTaskStatus() != ddd.wave.util.SubTaskStatus.CLOSED));
		}
		rows.sort(Comparator.comparing(Row::project, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Row::task, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Row::subtask, String.CASE_INSENSITIVE_ORDER));
		// Hundreds of projects can be in scope: search and page on the server so the page stays small and quick.
		String needle = q == null ? "" : q.trim().toLowerCase();
		if (!needle.isEmpty()) {
			rows = rows.stream().filter(x -> (x.project() + " " + x.task() + " " + x.subtask() + " " + x.supervisors())
					.toLowerCase().contains(needle)).collect(Collectors.toList());
		}
		final int size = 50;
		int pages = Math.max(1, (rows.size() + size - 1) / size);
		int current = Math.min(Math.max(page, 0), pages - 1);
		int fromIdx = current * size;
		model.addAttribute("total", rows.size());
		model.addAttribute("pageNo", current);
		model.addAttribute("pages", pages);
		model.addAttribute("shownFrom", rows.isEmpty() ? 0 : fromIdx + 1);
		model.addAttribute("shownTo", Math.min(rows.size(), fromIdx + size));
		model.addAttribute("q", q == null ? "" : q.trim());
		rows = rows.subList(fromIdx, Math.min(rows.size(), fromIdx + size));
		model.addAttribute("rows", rows);
		model.addAttribute("range", r);
		model.addAttribute("from", from);
		model.addAttribute("officeSupervisor", me.isOfficeSupervisor());
		model.addAttribute("office", me.getScopeLabel());
		return "supervisor-my-subtasks";
	}

	/** "Ann, Ben +3 more": keeps table rows one line high. */
	private static String shortList(List<String> names) {
		if (names.size() <= 2) return String.join(", ", names);
		return names.get(0) + ", " + names.get(1) + " +" + (names.size() - 2) + " more";
	}

	// ---- Office supervisor: project supervisors ----

	public record Person(Long id, String staffId, String name, String email, boolean active, String office, long subtasks) {
	}

	/** Project supervisors of the office: placed in the office, or on any of its projects' subtasks. */
	private List<Supervisor> projectSupervisors(Supervisor lead) {
		Set<Long> officeSubtasks = scope.officeWork(lead).stream().map(w -> w.subtask().getId()).collect(Collectors.toSet());
		Map<Long, Supervisor> out = new LinkedHashMap<>();
		for (Supervisor s : supervisors.findAll()) {
			if (s.getId() == lead.getId() || s.isArchived()) continue;
			if (lead.isOverallSupervisor()) { // the overall supervisor manages every other supervisor
				out.put(s.getId(), s);
				continue;
			}
			if (s.isOfficeSupervisor()) continue;
			boolean placed = s.getOffice() == lead.getOffice();
			boolean onOffice = s.getSubtasks().stream().anyMatch(x -> officeSubtasks.contains(x.getId()));
			if (placed || onOffice) out.put(s.getId(), s);
		}
		return new ArrayList<>(out.values());
	}

	private Supervisor lead(Principal principal) {
		Supervisor me = scope.find(principal.getName());
		return me != null && me.isOfficeSupervisor() ? me : null;
	}

	@GetMapping("/supervisor/project-supervisors")
	@Transactional(readOnly = true)
	public String projectSupervisorsPage(Principal principal, Model model) {
		Supervisor lead = lead(principal);
		if (lead == null) return "redirect:/supervisor/my-subtasks";
		Set<Long> officeSubtasks = scope.officeWork(lead).stream().map(w -> w.subtask().getId()).collect(Collectors.toSet());
		List<Person> people = projectSupervisors(lead).stream()
				.map(s -> new Person(s.getId(), s.getUsername(), s.getFullName(), s.getEmail(), s.isActive(),
						s.getOffice() == null ? "" : s.getOffice().name(),
						s.getSubtasks().stream().filter(x -> officeSubtasks.contains(x.getId())).count()))
				.sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER)).toList();
		model.addAttribute("people", people);
		model.addAttribute("office", lead.getScopeLabel());
		model.addAttribute("overall", lead.isOverallSupervisor());
		model.addAttribute("offices", List.of(Office.NBO, Office.PNH, Office.VTE, Office.OTHER));
		return "supervisor-project-supervisors";
	}

	@PostMapping("/supervisor/project-supervisors/add")
	@Transactional
	public String addProjectSupervisor(@RequestParam String fullName, @RequestParam String staffId,
			@RequestParam String email, @RequestParam(required = false) Office office, Principal principal,
			RedirectAttributes redirect) {
		Supervisor lead = lead(principal);
		if (lead == null) return "redirect:/supervisor/my-subtasks";
		String name = fullName == null ? "" : fullName.trim(), id = staffId == null ? "" : staffId.trim(),
				mail = email == null ? "" : email.trim().toLowerCase();
		String problem = name.isEmpty() || id.isEmpty() || mail.isEmpty() ? "Enter the name, Staff ID and email."
				: !mail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") ? "That email address does not look right."
				: users.findByUsername(id).isPresent() ? "Staff ID " + id + " is already used by someone."
				: users.existsByEmail(mail) ? "The email " + mail + " is already used by someone."
				: lead.isOverallSupervisor() && office == null ? "Pick the office they work in." : null;
		if (problem != null) {
			redirect.addFlashAttribute("teamError", problem);
			return "redirect:/supervisor/project-supervisors";
		}
		Supervisor s = new Supervisor();
		s.setFullName(name);
		s.setUsername(id);
		s.setEmail(mail);
		s.setPassword(accounts.unusablePassword()); // the welcome email sets theirs
		s.setMustChangePassword(true);
		s.setActive(true);
		Office where = lead.isOverallSupervisor() ? office : lead.getOffice();
		s.setOffice(where);
		Role role = roles.findByName("ROLE_SUPERVISOR");
		s.setRoles(new HashSet<>(List.of(role)));
		supervisors.save(s);
		redirect.addFlashAttribute("teamNotice", name + " was added as a project supervisor in " + where + ". "
				+ accounts.welcome(List.of(s), principal.getName()) + " Now give them their subtasks.");
		return "redirect:/supervisor/project-supervisors/" + s.getId();
	}

	public record Pick(Long id, String name, boolean on) {
	}

	@GetMapping("/supervisor/project-supervisors/{id}")
	@Transactional(readOnly = true)
	public String assignPage(@PathVariable Long id, Principal principal, Model model, RedirectAttributes redirect) {
		Supervisor lead = lead(principal);
		if (lead == null) return "redirect:/supervisor/my-subtasks";
		Supervisor target = projectSupervisors(lead).stream().filter(s -> Long.valueOf(s.getId()).equals(id)).findFirst().orElse(null);
		if (target == null) {
			redirect.addFlashAttribute("teamError", "That supervisor is not in your office.");
			return "redirect:/supervisor/project-supervisors";
		}
		Set<Long> has = target.getSubtasks().stream().map(Subtask::getId).collect(Collectors.toSet());
		// project > task > subtasks, each subtask once per task
		Map<String, Map<String, List<Pick>>> tree = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (Work w : scope.officeWork(lead)) {
			tree.computeIfAbsent(w.project().getProjectName(), k -> new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER))
					.computeIfAbsent(w.task().getTaskName(), k -> new ArrayList<>())
					.add(new Pick(w.subtask().getId(), w.subtask().getSubtaskName().trim(), has.contains(w.subtask().getId())));
		}
		tree.values().forEach(t -> t.values().forEach(l -> l.sort(Comparator.comparing(Pick::name, String.CASE_INSENSITIVE_ORDER))));
		model.addAttribute("target", target);
		model.addAttribute("tree", tree);
		model.addAttribute("office", lead.getScopeLabel());
		return "supervisor-assign-subtasks";
	}

	@PostMapping("/supervisor/project-supervisors/{id}")
	@Transactional
	public String assignSave(@PathVariable Long id, @RequestParam(required = false) List<Long> subtaskIds,
			Principal principal, RedirectAttributes redirect) {
		Supervisor lead = lead(principal);
		if (lead == null) return "redirect:/supervisor/my-subtasks";
		Supervisor target = projectSupervisors(lead).stream().filter(s -> Long.valueOf(s.getId()).equals(id)).findFirst().orElse(null);
		if (target == null) {
			redirect.addFlashAttribute("teamError", "That supervisor is not in your office.");
			return "redirect:/supervisor/project-supervisors";
		}
		Set<Long> wanted = subtaskIds == null ? Set.of() : new HashSet<>(subtaskIds);
		Map<Long, Subtask> office = new HashMap<>();
		scope.officeWork(lead).forEach(w -> office.put(w.subtask().getId(), w.subtask()));
		// Only the office's subtasks change; anything else they supervise stays as it is.
		target.getSubtasks().removeIf(s -> office.containsKey(s.getId()) && !wanted.contains(s.getId()));
		Set<Long> has = target.getSubtasks().stream().map(Subtask::getId).collect(Collectors.toSet());
		wanted.stream().filter(office::containsKey).filter(x -> !has.contains(x)).forEach(x -> target.getSubtasks().add(office.get(x)));
		if (!lead.isOverallSupervisor()) target.setOffice(lead.getOffice());
		supervisors.save(target);
		long n = target.getSubtasks().stream().filter(s -> office.containsKey(s.getId())).count();
		redirect.addFlashAttribute("teamNotice", target.getFullName() + " now supervises " + n + " subtask(s) in " + lead.getScopeLabel() + ".");
		return "redirect:/supervisor/project-supervisors";
	}

	// ---- Supervisors of a subtask: admins, the task's project manager or the office supervisor add and remove them ----

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.SubtaskSupervisors subtaskSupervisors;

	private static String backTo(String referer, Long subtaskId) {
		if (referer != null) {
			try {
				var u = java.net.URI.create(referer);
				String path = u.getPath();
				if (path != null && path.startsWith("/") && !path.startsWith("//"))
					return "redirect:" + path + (u.getQuery() == null ? "" : "?" + u.getQuery());
			} catch (IllegalArgumentException ignored) {
				// fall through
			}
		}
		return "redirect:/supervisor/view-employees/" + subtaskId;
	}

	@PostMapping("/supervisor/subtask/{subtaskId}/supervisors/add")
	@Transactional
	public String addSupervisors(@PathVariable Long subtaskId, @RequestParam(required = false) List<Long> supervisorIds,
			org.springframework.security.core.Authentication auth,
			@org.springframework.web.bind.annotation.RequestHeader(value = "Referer", required = false) String referer,
			RedirectAttributes redirect) {
		String back = backTo(referer, subtaskId);
		if (!subtaskSupervisors.mayManage(auth, subtaskId)) {
			redirect.addFlashAttribute("supError", "Only an admin, the project manager or the office supervisor can change who supervises this subtask.");
			return back;
		}
		if (supervisorIds == null || supervisorIds.isEmpty()) {
			redirect.addFlashAttribute("supError", "Pick at least one supervisor to add.");
			return back;
		}
		int n = subtaskSupervisors.add(subtaskId, supervisorIds);
		redirect.addFlashAttribute("supNotice", n == 0 ? "They already supervise this subtask."
				: n + (n == 1 ? " supervisor was" : " supervisors were") + " added to this subtask.");
		return back;
	}

	@PostMapping("/supervisor/subtask/{subtaskId}/supervisors/{supervisorId}/remove")
	@Transactional
	public String removeSupervisor(@PathVariable Long subtaskId, @PathVariable Long supervisorId,
			org.springframework.security.core.Authentication auth,
			@org.springframework.web.bind.annotation.RequestHeader(value = "Referer", required = false) String referer,
			RedirectAttributes redirect) {
		String back = backTo(referer, subtaskId);
		if (!subtaskSupervisors.mayManage(auth, subtaskId)) {
			redirect.addFlashAttribute("supError", "Only an admin, the project manager or the office supervisor can change who supervises this subtask.");
			return back;
		}
		String name = subtaskSupervisors.nameOf(supervisorId);
		int n = subtaskSupervisors.remove(subtaskId, supervisorId);
		redirect.addFlashAttribute(n == 0 ? "supError" : "supNotice", n == 0 ? "They do not supervise this subtask."
				: name + " no longer supervises this subtask.");
		return back;
	}

	// ---- Members of a subtask and its open/closed state (supervisor overseeing it, or an admin) ----

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.WorkRights rights;

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.Inbox inbox;

	private boolean mayManage(Long subtaskId, Principal principal, jakarta.servlet.http.HttpServletRequest request) {
		// Admins, project managers and office supervisors assign and move people; project supervisors do not.
		// Limiting a person to particular subtasks is for admins; everyone else assigns people to projects.
		return request.isUserInRole("ADMIN") || request.isUserInRole("SUPERADMIN");
	}

	@PostMapping("/supervisor/subtask/{subtaskId}/members/add")
	@Transactional
	public String addMembers(@PathVariable Long subtaskId, @RequestParam(required = false) List<Long> employeeIds,
			Principal principal, jakarta.servlet.http.HttpServletRequest request, RedirectAttributes redirect) {
		String back = "redirect:/supervisor/view-employees/" + subtaskId;
		if (!mayManage(subtaskId, principal, request)) {
			redirect.addFlashAttribute("memberError", "Only an admin can give a subtask to particular people. Assign them to the project instead.");
			return back;
		}
		if (employeeIds == null || employeeIds.isEmpty()) {
			redirect.addFlashAttribute("memberError", "Pick at least one person to add.");
			return back;
		}
		int added = 0;
		for (Long id : new HashSet<>(employeeIds)) {
			// Only real employee accounts, and only once each; one row per link, nothing else touched.
			int one = jdbc.update("insert into subtask_employee (subtask_id, employee_id) select ?, u.id from user u "
					+ "where u.id = ? and u.user_type = 'Employee' and not exists (select 1 from subtask_employee x "
					+ "where x.subtask_id = ? and x.employee_id = u.id)", subtaskId, id, subtaskId);
			if (one > 0) inbox.assigned(id, subtaskId);
			added += one;
		}
		redirect.addFlashAttribute("memberNotice", added == 0 ? "They were already on this subtask."
				: added + (added == 1 ? " person was" : " people were") + " added. They can enter work on it now.");
		return back;
	}

	@PostMapping("/supervisor/subtask/{subtaskId}/members/{employeeId}/remove")
	@Transactional
	public String removeMember(@PathVariable Long subtaskId, @PathVariable Long employeeId, Principal principal,
			jakarta.servlet.http.HttpServletRequest request, RedirectAttributes redirect) {
		String back = "redirect:/supervisor/view-employees/" + subtaskId;
		if (!mayManage(subtaskId, principal, request)) {
			redirect.addFlashAttribute("memberError", "Only admins, project managers and office supervisors can change who works on a subtask.");
			return back;
		}
		String name = users.findById(employeeId).map(u -> u.getFullName()).orElse("They");
		int n = jdbc.update("delete from subtask_employee where subtask_id = ? and employee_id = ?", subtaskId, employeeId);
		if (n > 0) inbox.unassigned(employeeId, subtaskId);
		redirect.addFlashAttribute(n == 0 ? "memberError" : "memberNotice", n == 0 ? "They were not on this subtask."
				: name + " was removed from this subtask. Their past entries are kept.");
		return back;
	}

	@PostMapping("/supervisor/subtask/{subtaskId}/status")
	@Transactional
	public String toggleStatus(@PathVariable Long subtaskId, @RequestParam(required = false) String back,
			Principal principal, jakarta.servlet.http.HttpServletRequest request, RedirectAttributes redirect) {
		String to = "people".equals(back) ? "redirect:/supervisor/view-employees/" + subtaskId : "redirect:/supervisor/my-subtasks";
		if (!mayManage(subtaskId, principal, request)) {
			redirect.addFlashAttribute("memberError", "Only admins, project managers and office supervisors can change who works on a subtask.");
			return to;
		}
		subtasks.findById(subtaskId).ifPresent(s -> {
			boolean close = s.getSubTaskStatus() != ddd.wave.util.SubTaskStatus.CLOSED;
			s.setSubTaskStatus(close ? ddd.wave.util.SubTaskStatus.CLOSED : ddd.wave.util.SubTaskStatus.OPEN);
			subtasks.save(s);
			redirect.addFlashAttribute("memberNotice", s.getSubtaskName().trim() + (close
					? " is closed. People can no longer enter work on it." : " is open again. People can enter work on it."));
		});
		return to;
	}

	// ---- Employee batch upload: a ready template ----

	@GetMapping("/supervisor/batch-employee-upload/template")
	public void uploadTemplate(jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
		try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
			var text = wb.createCellStyle();
			text.setDataFormat(wb.createDataFormat().getFormat("@"));   // Staff IDs like 00123 keep their zeros
			var sample = wb.createCellStyle();
			sample.cloneStyleFrom(text);
			var grey = wb.createFont();
			grey.setItalic(true);
			grey.setColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_50_PERCENT.getIndex());
			sample.setFont(grey);

			var sh = wb.createSheet("Employees");
			String[] cols = { "Full Name", "Staff ID", "Email" };
			var h = sh.createRow(0);
			for (int c = 0; c < cols.length; c++) {
				h.createCell(c).setCellValue(cols[c]);
				sh.setDefaultColumnStyle(c, text);
			}
			// Sample rows show the format. Rows whose Staff ID starts with EXAMPLE are skipped on upload.
			String[][] rows = { { "Jane Wanjiru", "EXAMPLE1", "jane.wanjiru@example.com" },
					{ "Peter Otieno", "EXAMPLE2", "peter.otieno@example.com" } };
			for (int r = 0; r < rows.length; r++) {
				var row = sh.createRow(r + 1);
				for (int c = 0; c < 3; c++) {
					row.createCell(c).setCellValue(rows[r][c]);
					row.getCell(c).setCellStyle(sample);
				}
			}

			var help = wb.createSheet("How to fill");
			String[] lines = { "How to fill the Employees sheet",
					"1. One row per person: Full Name, Staff ID and Email. All three are needed.",
					"2. Replace the two grey sample rows (Staff ID EXAMPLE1 / EXAMPLE2 are ignored anyway).",
					"3. Do not rename or move the column headings in row 1.",
					"4. You choose the subtasks on the upload page, from a list with project and task names, so nobody is put on the wrong one.",
					"5. Accounts are created for you: each person is emailed their sign-in details and chooses their own password at first sign-in.",
					"6. Downtime (breaks, leave, training...) is added to everyone automatically.",
					"7. Up to 200 people per file." };
			for (int i = 0; i < lines.length; i++) help.createRow(i).createCell(0).setCellValue(lines[i]);

			ddd.wave.util.ReportDownloads.applyLook(wb);   // navy headings, banding, filters, frozen heading row
			sh.setColumnWidth(0, 32 * 256);
			sh.setColumnWidth(1, 18 * 256);
			sh.setColumnWidth(2, 40 * 256);
			help.setColumnWidth(0, 120 * 256);
			wb.setActiveSheet(0);
			response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
			response.setHeader("Content-Disposition", "attachment; filename=\"wave-employee-upload-template.xlsx\"");
			wb.write(response.getOutputStream());
		}
	}

	// ---- Admin: office supervisors ----

	@GetMapping("/admin/office-supervisors")
	@Transactional(readOnly = true)
	public String officeSupervisors(Model model) {
		List<Supervisor> all = supervisors.findAll().stream().filter(s -> !s.isArchived())
				.sorted(Comparator.comparing(Supervisor::getFullName, String.CASE_INSENSITIVE_ORDER)).toList();
		model.addAttribute("leads", all.stream().filter(Supervisor::isOfficeSupervisor).toList());
		model.addAttribute("supervisors", all);
		model.addAttribute("offices", List.of(Office.NBO, Office.PNH, Office.VTE, Office.OTHER));
		return "admin-office-supervisors";
	}

	@PostMapping("/admin/office-supervisors")
	@Transactional
	public String makeOfficeSupervisor(@RequestParam(required = false) Long supervisorId,
			@RequestParam(required = false) Office office, RedirectAttributes redirect) {
		Supervisor s = supervisorId == null ? null : supervisors.findById(supervisorId).orElse(null);
		if (s == null) {
			redirect.addFlashAttribute("officeError", "Pick the supervisor.");
			return "redirect:/admin/office-supervisors";
		}
		s.setOffice(office);
		s.setOfficeSupervisor(true);
		supervisors.save(s);
		redirect.addFlashAttribute("officeNotice", office == null
				? s.getFullName() + " is now the overall supervisor. They oversee every active project in every office, and all supervisors."
				: s.getFullName() + " is now the office supervisor for " + office + ". They oversee every active " + office
						+ " project and its project supervisors.");
		return "redirect:/admin/office-supervisors";
	}

	@PostMapping("/admin/office-supervisors/{id}/remove")
	@Transactional
	public String removeOfficeSupervisor(@PathVariable Long id, RedirectAttributes redirect) {
		supervisors.findById(id).ifPresent(s -> {
			s.setOfficeSupervisor(false);
			supervisors.save(s);
			redirect.addFlashAttribute("officeNotice", s.getFullName() + " is a project supervisor again (office "
					+ (s.getOffice() == null ? "none" : s.getOffice()) + "). Their own subtasks are unchanged.");
		});
		return "redirect:/admin/office-supervisors";
	}
}
