package ddd.wave.controller;

import java.security.Principal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.BackfillRequest;
import ddd.wave.entity.Employee;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.BackfillRequestRepository;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.ProjectRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.TaskRepository;
import ddd.wave.service.BackfillService;
import jakarta.servlet.http.HttpServletRequest;

/** Backfill requests: entries for days more than two days past wait here until a supervisor, manager or admin approves. */
@Controller
public class BackfillController {

	public record Row(Long id, String person, String kind, String when, String what, String reason, String status,
			String requested, String decidedBy, String decisionNote, boolean canDecide, boolean mine) {
	}

	private final BackfillRequestRepository requests;
	private final BackfillService service;
	private final EmployeeRepository employees;
	private final SubtaskRepository subtasks;
	private final TaskRepository tasks;
	private final ProjectRepository projects;

	public BackfillController(BackfillRequestRepository requests, BackfillService service, EmployeeRepository employees,
			SubtaskRepository subtasks, TaskRepository tasks, ProjectRepository projects) {
		this.requests = requests;
		this.service = service;
		this.employees = employees;
		this.subtasks = subtasks;
		this.tasks = tasks;
		this.projects = projects;
	}

	private static boolean admin(HttpServletRequest r) {
		return r.isUserInRole("ADMIN") || r.isUserInRole("SUPERADMIN");
	}

	private Row row(BackfillRequest r, String me, boolean admin, Long myEmployeeId) {
		String person = employees.findById(r.getEmployeeId()).map(Employee::getFullName).orElse("?");
		Subtask s = r.getSubtaskId() == null ? null : subtasks.findById(r.getSubtaskId()).orElse(null);
		String where = (r.getProjectId() == null ? "" : projects.findById(r.getProjectId()).map(p -> p.getProjectName()).orElse("") + " > ")
				+ (r.getTaskId() == null ? "" : tasks.findById(r.getTaskId()).map(t -> t.getTaskName()).orElse("") + " > ")
				+ (s == null ? "" : String.valueOf(s.getSubtaskName()).trim());
		boolean leave = BackfillRequest.LEAVE.equals(r.getKind());
		String when = leave ? r.getForDate() + " for " + r.getDays() + " working day(s)" : r.getForDate() + (r.getStartTime() == null ? ""
				: ", " + r.getStartTime() + " to " + r.getEndTime());
		String what = leave ? r.getLeaveType() : where;
		boolean pending = BackfillRequest.PENDING.equals(r.getStatus());
		boolean mine = myEmployeeId != null && myEmployeeId.equals(r.getEmployeeId());
		return new Row(r.getId(), person, !leave ? "Work" : "Public Holiday".equals(r.getLeaveType()) ? "Holiday" : "Leave", when, what, r.getReason(), r.getStatus(),
				String.valueOf(r.getRequestedAt()).replace('T', ' ').substring(0, 16), r.getDecidedBy(), r.getDecisionNote(),
				pending && !mine && service.mayDecide(me, admin, r), mine);
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.UserRepository users;

	private static final int PER_PAGE = 50;

	/** Every request an admin may see, filtered and one page at a time. */
	private void everything(Model model, Principal who, boolean superAdmin, String office, String status, String type,
			String from, String to, String q, int page, Long myId) {
		var mine = users.findByUsername(who.getName()).map(u -> u.getOffice()).orElse(null);
		var own = superAdmin ? null : mine;
		ddd.wave.util.Office picked = null;
		for (var o : ddd.wave.util.Office.values()) if (own == null && o.name().equals(office)) picked = o;
		var all = requests.findAll(org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "requestedAt"));
		var people = new java.util.HashMap<Long, Employee>();
		employees.findAllById(all.stream().map(BackfillRequest::getEmployeeId).distinct().toList())
				.forEach(e -> people.put((long) e.getId(), e));
		java.time.LocalDate first = date(from), last = date(to);
		String term = q.trim().toLowerCase(java.util.Locale.ROOT);
		ddd.wave.util.Office wanted = picked;
		var found = all.stream().filter(r -> {
			Employee e = people.get(r.getEmployeeId());
			if (own != null && e != null && e.getOffice() != null && e.getOffice() != own) return false;
			if (wanted != null && (e == null || e.getOffice() != wanted)) return false;
			if (!status.isEmpty() && !status.equals(r.getStatus())) return false;
			if (!type.isEmpty() && !type.equals(kind(r))) return false;
			if (first != null && r.getForDate().isBefore(first)) return false;
			if (last != null && r.getForDate().isAfter(last)) return false;
			return term.isEmpty() || ((e == null ? "" : e.getFullName() + " " + e.getUsername()) + " " + r.getReason() + " " + r.getLeaveType())
					.toLowerCase(java.util.Locale.ROOT).contains(term);
		}).toList();
		int pages = Math.max(1, (found.size() + PER_PAGE - 1) / PER_PAGE), at = Math.max(0, Math.min(page, pages - 1));
		var rows = found.stream().skip((long) at * PER_PAGE).limit(PER_PAGE).map(r -> row(r, who.getName(), true, myId)).toList();
		model.addAttribute("allRows", rows);
		model.addAttribute("total", found.size());
		model.addAttribute("page", at);
		model.addAttribute("pages", pages);
		model.addAttribute("offices", own == null ? ddd.wave.util.Office.values() : null);
		model.addAttribute("scope", own == null ? "all offices" : own.name() + " (and people with no office set)");
		model.addAttribute("fOffice", picked == null ? "" : picked.name());
		model.addAttribute("fStatus", status);
		model.addAttribute("fType", type);
		model.addAttribute("fFrom", first == null ? "" : first.toString());
		model.addAttribute("fTo", last == null ? "" : last.toString());
		model.addAttribute("fQ", q.trim());
	}

	private static java.time.LocalDate date(String s) {
		try {
			return s == null || s.isBlank() ? null : java.time.LocalDate.parse(s);
		} catch (java.time.format.DateTimeParseException e) {
			return null;
		}
	}

	private static String kind(BackfillRequest r) {
		return !BackfillRequest.LEAVE.equals(r.getKind()) ? "Work" : "Public Holiday".equals(r.getLeaveType()) ? "Holiday" : "Leave";
	}

	@GetMapping("/backfill")
	public String page(Model model, Principal who, HttpServletRequest request,
			@RequestParam(defaultValue = "") String office, @RequestParam(defaultValue = "") String status,
			@RequestParam(defaultValue = "") String type, @RequestParam(defaultValue = "") String from,
			@RequestParam(defaultValue = "") String to, @RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "0") int page) {
		boolean admin = admin(request);
		Employee me = employees.findByUsername(who.getName());
		Long myId = me == null ? null : me.getId();
		List<Row> mineRows = new ArrayList<>(), toDecide = new ArrayList<>(), decided = new ArrayList<>();
		if (me != null) requests.findByEmployeeIdOrderByRequestedAtDesc(me.getId()).forEach(r -> mineRows.add(row(r, who.getName(), admin, myId)));
		if (!request.isUserInRole("EMPLOYEE") || request.isUserInRole("SUPERVISOR") || request.isUserInRole("MANAGER") || admin) {
			for (BackfillRequest r : requests.findByStatusOrderByRequestedAtAsc(BackfillRequest.PENDING)) {
				Row x = row(r, who.getName(), admin, myId);
				if (x.canDecide()) toDecide.add(x);
			}
			if (!admin) for (BackfillRequest r : requests.findTop50ByStatusNotOrderByDecidedAtDesc(BackfillRequest.PENDING)) {
				if (who.getName().equals(r.getDecidedBy()) || service.mayDecide(who.getName(), admin, r)) decided.add(row(r, who.getName(), admin, myId));
			}
		}
		model.addAttribute("isAdmin", admin);
		if (admin) everything(model, who, request.isUserInRole("SUPERADMIN") || request.isUserInRole("SOLUTIONS"), office, status, type, from, to, q, page, myId);
		model.addAttribute("isStaff", me != null);
		java.time.LocalDate today = java.time.LocalDate.now();
		model.addAttribute("today", today.toString());
		model.addAttribute("workFrom", today.minusDays(31).toString());
		model.addAttribute("yesterday", today.minusDays(1).toString());
		var types = new ArrayList<>(ddd.wave.config.CompanyActivity.LEAVE_TYPES);
		types.add(0, "Public Holiday");
		model.addAttribute("leaveTypes", types);
		model.addAttribute("mineRows", mineRows);
		model.addAttribute("toDecide", toDecide);
		model.addAttribute("decided", decided);
		return "backfill";
	}

	private String decide(Long id, String note, boolean approve, Principal who, HttpServletRequest request, RedirectAttributes ra) {
		BackfillRequest r = requests.findById(id).orElse(null);
		Employee me = employees.findByUsername(who.getName());
		String error;
		if (r == null) error = "That request does not exist.";
		else if (me != null && me.getId() == r.getEmployeeId()) error = "You cannot decide your own request.";
		else if (!service.mayDecide(who.getName(), admin(request), r)) error = "This request is not yours to decide.";
		else error = approve ? service.approve(id, who.getName(), note) : service.decline(id, who.getName(), note);
		ra.addFlashAttribute("waveNotice", error != null ? error : approve ? "Approved. The entry is now in the person's logs." : "Declined. The person has been told.");
		ra.addFlashAttribute("waveNoticeType", error != null ? "error" : "success");
		return "redirect:/backfill";
	}

	@PostMapping("/backfill/{id}/approve")
	public String approve(@PathVariable Long id, @RequestParam(required = false) String note, Principal who,
			HttpServletRequest request, RedirectAttributes ra) {
		return decide(id, note, true, who, request, ra);
	}

	@PostMapping("/backfill/{id}/decline")
	public String decline(@PathVariable Long id, @RequestParam(required = false) String note, Principal who,
			HttpServletRequest request, RedirectAttributes ra) {
		return decide(id, note, false, who, request, ra);
	}
}
