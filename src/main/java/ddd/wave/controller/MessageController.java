package ddd.wave.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.fasterxml.jackson.databind.ObjectMapper;

import ddd.wave.config.CompanyActivity;
import ddd.wave.service.MailService;
import ddd.wave.service.MonthlySummaryService;
import ddd.wave.service.ReportScope;

/** Supervisors, admins and managers write to the people in their team, optionally with each person's own figures. */
@Controller
public class MessageController {

	private final JdbcTemplate jdbc;
	private final ReportScope reportScope;
	private final MailService mail;
	private final MonthlySummaryService summaries;

	private final ddd.wave.service.EmailTemplates templates;
	private final ddd.wave.repo.EmailLogRepository emailLogs;

	public MessageController(JdbcTemplate jdbc, ReportScope reportScope, MailService mail, MonthlySummaryService summaries,
			ddd.wave.service.EmailTemplates templates, ddd.wave.repo.EmailLogRepository emailLogs) {
		this.templates = templates;
		this.emailLogs = emailLogs;
		this.jdbc = jdbc;
		this.reportScope = reportScope;
		this.mail = mail;
		this.summaries = summaries;
	}

	public record Person(long id, String name, String staffId, String email, String role) {
		public boolean isEmployee() {
			return "Employee".equals(role);
		}
	}

	/** Who this person may write to, and the groups for picking many at once. */
	private record Team(Map<Long, Person> people, Map<String, Set<Long>> projects, Map<String, Set<Long>> subtasks,
			Map<String, Set<Long>> tasks, Map<String, Set<Long>> staff) {
	}

	private static String roleLabel(String type) {
		return switch (String.valueOf(type)) {
		case "Admin", "SuperAdmin" -> "Admin";
		case "Supervisor" -> "Supervisor";
		case "ProjectManager" -> "Project manager";
		case "SolutionsManager" -> "Solutions manager";
		default -> "Employee";
		};
	}

	private Team team(Authentication auth) {
		var layout = reportScope.layoutFor(auth);
		boolean everyone = PersonReportController.seesEveryone(auth) && layout.everyOffice();
		Map<Long, Set<Long>> membersOf = new java.util.HashMap<>();
		Map<Long, Person> active = new java.util.HashMap<>();
		Map<Long, Person> staffPeople = new java.util.HashMap<>();
		Map<String, Set<Long>> staff = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (var r : jdbc.queryForList("select id, full_name, username, email, user_type, office, office_supervisor from user "
				+ "where is_active = 1 and coalesce(archived, 0) = 0 and username not in ('DddDefaultSupervisor', 'DddDefaultPm')")) {
			long id = ((Number) r.get("id")).longValue();
			String type = String.valueOf(r.get("user_type"));
			Person p = new Person(id, String.valueOf(r.get("full_name")).trim(), String.valueOf(r.get("username")),
					r.get("email") == null ? "" : String.valueOf(r.get("email")), roleLabel(type));
			if (p.isEmployee()) { active.put(id, p); continue; }
			staffPeople.put(id, p);
			String office = r.get("office") == null ? null : String.valueOf(r.get("office"));
			boolean officeSup = r.get("office_supervisor") != null && (r.get("office_supervisor") instanceof Boolean b ? b
					: ((Number) r.get("office_supervisor")).intValue() == 1);
			switch (p.role()) {
			case "Admin" -> {
				staff.computeIfAbsent("Admins · all", k -> new HashSet<>()).add(id);
				if (office != null) staff.computeIfAbsent("Admins · " + office, k -> new HashSet<>()).add(id);
			}
			case "Supervisor" -> {
				staff.computeIfAbsent("Supervisors · all", k -> new HashSet<>()).add(id);
				if (office != null) staff.computeIfAbsent("Supervisors · " + office, k -> new HashSet<>()).add(id);
				if (officeSup) {
					staff.computeIfAbsent("Office supervisors · all", k -> new HashSet<>()).add(id);
					if (office != null) staff.computeIfAbsent("Office supervisors · " + office, k -> new HashSet<>()).add(id);
				}
			}
			case "Project manager" -> staff.computeIfAbsent("Project managers · all", k -> new HashSet<>()).add(id);
			default -> { }
			}
		}
		Map<Long, Set<Long>> supervisorsOf = new java.util.HashMap<>();
		for (var r : jdbc.queryForList("select subtask_id, supervisor_id from supervisor_subtask"))
			supervisorsOf.computeIfAbsent(((Number) r.get("subtask_id")).longValue(), k -> new HashSet<>())
					.add(((Number) r.get("supervisor_id")).longValue());
		for (var r : jdbc.queryForList("select subtask_id, employee_id from subtask_employee"))
			membersOf.computeIfAbsent(((Number) r.get("subtask_id")).longValue(), k -> new HashSet<>())
					.add(((Number) r.get("employee_id")).longValue());
		Set<Long> allowed = new HashSet<>();
		Map<String, Set<Long>> projects = new TreeMap<>(String.CASE_INSENSITIVE_ORDER), subtasks = new TreeMap<>(String.CASE_INSENSITIVE_ORDER),
				tasks = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (var w : layout.work()) {
			if (CompanyActivity.isSharedDowntimeTask(w.task().getTaskName())) continue;
			Set<Long> sups = new HashSet<>(supervisorsOf.getOrDefault(w.subtask().getId(), Set.of()));
			sups.retainAll(staffPeople.keySet());
			if (!sups.isEmpty())
				staff.computeIfAbsent("Supervisors of " + CompanyActivity.projectLabel(w.project()), k -> new HashSet<>()).addAll(sups);
			Set<Long> on = new HashSet<>(membersOf.getOrDefault(w.subtask().getId(), Set.of()));
			on.retainAll(active.keySet());
			if (on.isEmpty()) continue;
			allowed.addAll(on);
			String project = CompanyActivity.projectLabel(w.project());
			projects.computeIfAbsent(project, k -> new HashSet<>()).addAll(on);
			subtasks.computeIfAbsent(project + "  ›  " + w.task().getTaskName() + "  ›  " + w.subtask().getSubtaskName().trim(),
					k -> new HashSet<>()).addAll(on);
			tasks.computeIfAbsent(project + "  ›  " + w.task().getTaskName(), k -> new HashSet<>()).addAll(on);
		}
		if (everyone) allowed.addAll(active.keySet());
		Map<Long, Person> people = new LinkedHashMap<>();
		allowed.stream().map(active::get).sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).forEach(p -> people.put(p.id(), p));
		// Staff (admins, supervisors, managers) can always be written to, alone or as a group.
		staffPeople.values().stream().filter(p -> !p.staffId().equals(auth.getName()))
				.sorted((a, b) -> a.name().compareToIgnoreCase(b.name())).forEach(p -> people.put(p.id(), p));
		return new Team(people, projects, subtasks, tasks, staff);
	}

	@GetMapping("/messages/compose")
	@Transactional(readOnly = true)
	public String compose(@RequestParam(required = false) List<Long> to, Authentication auth, Model model) throws Exception {
		Team t = team(auth);
		model.addAttribute("people", t.people().values());
		model.addAttribute("preselected", to == null ? List.of() : to.stream().filter(t.people()::containsKey).toList());
		ObjectMapper json = new ObjectMapper();
		model.addAttribute("groupsJson", json.writeValueAsString(Map.of("projects", t.projects(), "subtasks", t.subtasks(), "tasks", t.tasks(), "staff", t.staff()))
				.replace("</", "<\\/"));
		model.addAttribute("mailOn", mail.isEnabled());
		// Starting points for the message, written (and changeable) on Settings › Email › Templates.
		Map<String, Map<String, String>> starters = new LinkedHashMap<>();
		for (String k : List.of("message-praise", "message-below", "message-entries"))
			starters.put(k, Map.of("label", templates.get(k).label().replace("Starter: ", ""), "subject", templates.part(k, "subject"),
					"body", templates.part(k, "body")));
		model.addAttribute("startersJson", json.writeValueAsString(starters));
		return "messages-compose";
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.Inbox inbox;
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.repo.UserRepository users;

	@PostMapping("/messages/send")
	@Transactional
	public String send(@RequestParam(required = false) List<Long> to, @RequestParam String subject, @RequestParam String body,
			@RequestParam(defaultValue = "none") String figures, @RequestParam(defaultValue = "false") boolean copyMe,
			@RequestParam(defaultValue = "false") boolean inApp, Authentication auth, RedirectAttributes ra) {
		Team t = team(auth);
		List<Person> targets = to == null ? List.of() : to.stream().distinct().map(t.people()::get).filter(java.util.Objects::nonNull).toList();
		if (targets.isEmpty() || subject.isBlank() || body.isBlank()) {
			ra.addFlashAttribute("waveNotice", "Choose at least one person and write a subject and a message.");
			return "redirect:/messages/compose";
		}
		var me = jdbc.queryForList("select full_name, email from user where username = ?", auth.getName());
		String myName = me.isEmpty() ? auth.getName() : String.valueOf(me.get(0).get("full_name")).trim();
		String myEmail = me.isEmpty() || me.get(0).get("email") == null ? null : String.valueOf(me.get(0).get("email"));

		LocalDate today = LocalDate.now(), from = null, until = today;
		String period = null;
		switch (figures) {
		case "week" -> { from = today.with(DayOfWeek.MONDAY); period = "this week"; }
		case "month" -> { from = today.withDayOfMonth(1); period = "this month"; }
		case "last-month" -> { YearMonth m = YearMonth.from(today).minusMonths(1); from = m.atDay(1); until = m.atEndOfMonth();
			period = m.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")); }
		default -> { }
		}
		String batch = MailService.newBatch();
		int sent = 0, noEmail = 0, posted = 0;
		ddd.wave.entity.User sender = users.findByUsername(auth.getName()).orElse(null);
		for (Person p : targets) {
			if (inApp) { // the same words in their WAVE Messages and bell, whether or not they have an email address
				if (inbox.post(p.id(), ddd.wave.entity.UserNotice.MESSAGE, subject.trim(),
						body.replace("{name}", ddd.wave.service.EmailTemplates.displayName(p.name(), p.email())), null, null, sender,
						mail.isEnabled() && p.email().contains("@")) != null)
					posted++;
			}
			if (p.email().isBlank() || !p.email().contains("@")) { noEmail++; continue; }
			StringBuilder b = new StringBuilder();
			b.append("<h1 style=\"margin:0 0 20px;font-size:22px;line-height:1.3;font-weight:700;color:#1f2a44\">")
					.append(MailService.esc(subject.trim())).append("</h1>");
			Map<String, String> v = Map.of("name", ddd.wave.service.EmailTemplates.displayName(p.name(), p.email()));
			b.append(ddd.wave.service.EmailTemplates.text(templates.greeting(), v));
			b.append(ddd.wave.service.EmailTemplates.text(body, v));
			if (from != null && p.isEmployee()) {
				var s = summaries.summaries(from, until, p.id());
				if (!s.isEmpty() && s.get(0).entries() > 0)
					b.append("<h2 style=\"font-size:16px;margin:22px 0 8px;color:#1f2a44\">Your work, ").append(MailService.esc(period)).append("</h2>")
							.append(summaries.table(s.get(0)));
				else b.append(ddd.wave.service.EmailTemplates.text("No work was recorded in WAVE for you " + (period.startsWith("this") ? period : "in " + period)
						+ ". If you worked during this time, please let me know so that your entries can be added.", Map.of()));
			}
			b.append("<div style=\"margin-top:26px\">").append(ddd.wave.service.EmailTemplates.text("Kind regards,\n" + myName, Map.of())).append("</div>");
			mail.send(new MailService.Outgoing(p.email(), p.name(), subject.trim(), b.toString(), myEmail, "message", batch, auth.getName()));
			sent++;
		}
		if (copyMe && myEmail != null) {
			String names = targets.stream().filter(p -> p.email().contains("@")).map(Person::name).limit(30)
					.collect(java.util.stream.Collectors.joining(", "));
			if (sent > 30) names += " and " + (sent - 30) + " more";
			StringBuilder c = new StringBuilder();
			c.append("<h1 style=\"margin:0 0 20px;font-size:22px;line-height:1.3;font-weight:700;color:#1f2a44\">Your message was sent</h1>");
			c.append(ddd.wave.service.EmailTemplates.text(templates.greeting(), Map.of("name", ddd.wave.service.EmailTemplates.displayName(myName, myEmail))));
			c.append(ddd.wave.service.EmailTemplates.text("This is your copy of the message you sent to " + sent + (sent == 1 ? " person" : " people")
					+ ". Each of them received it with their own name" + (from != null ? " and their own figures" : "") + ", and replies come back to you.", Map.of()));
			c.append(MailService.facts(new String[][] { { "Subject", subject.trim() }, { "Sent to", names } }));
			c.append("<div style=\"margin:22px 0 0;padding:18px 20px;border-left:3px solid #304675;background:#f7f9fc;border-radius:8px\">")
					.append(ddd.wave.service.EmailTemplates.text(body, Map.of("name", "(their name)"))).append("</div>");
			mail.send(new MailService.Outgoing(myEmail, myName, "Copy: " + subject.trim(), c.toString(), null, "message-copy", batch + "-copy", auth.getName()));
		}
		String what = sent + (sent == 1 ? " person" : " people");
		ra.addFlashAttribute("waveNotice", (mail.isEnabled() ? "Your message is on its way to " + what + "."
				: "Email is switched off, so no email left WAVE (" + what + " would have received it).")
				+ (noEmail > 0 ? " " + noEmail + " had no email address." : "")
				+ (posted > 0 ? " It is in the WAVE Messages of " + posted + (posted == 1 ? " person." : " people.") : ""));
		ra.addFlashAttribute("batch", batch);
		return "redirect:/messages/sent/" + batch;
	}

	public record Delivery(String name, String email, String status, String error, String when) {
	}

	/** What happened to each email of one send: sent, failed (and why) or not sent. */
	@GetMapping("/messages/sent/{batch}")
	public String sent(@org.springframework.web.bind.annotation.PathVariable String batch,
			@org.springframework.web.bind.annotation.RequestParam(required = false) String status, Authentication auth, Model model) {
		var rows = emailLogs.findByBatchOrderByIdAsc(batch).stream()
				.filter(e -> auth.getName().equals(e.getSentBy()) || auth.getAuthorities().stream()
						.anyMatch(a -> java.util.List.of("ROLE_ADMIN", "ROLE_SUPERADMIN", "ROLE_SOLUTIONS", "ROLE_MANAGER").contains(a.getAuthority())))
				.toList();
		if (rows.isEmpty()) return "redirect:/messages/compose";
		var fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm");
		model.addAttribute("subject", rows.get(0).getSubject());
		String only = status == null ? "" : status.toUpperCase(java.util.Locale.ROOT);
		model.addAttribute("status", only);
		model.addAttribute("rows", rows.stream().filter(e -> only.isEmpty() || only.equals(e.getStatus())).map(e -> new Delivery(e.getToName() == null ? e.getToAddress() : e.getToName(), e.getToAddress(),
				e.getStatus(), e.getError(), (e.getDoneAt() == null ? e.getCreatedAt() : e.getDoneAt()).format(fmt))).toList());
		model.addAttribute("total", rows.size());
		model.addAttribute("sentCount", rows.stream().filter(e -> "SENT".equals(e.getStatus())).count());
		model.addAttribute("failedCount", rows.stream().filter(e -> "FAILED".equals(e.getStatus())).count());
		model.addAttribute("offCount", rows.stream().filter(e -> "OFF".equals(e.getStatus())).count());
		model.addAttribute("queuedCount", rows.stream().filter(e -> "QUEUED".equals(e.getStatus())).count());
		model.addAttribute("batch", batch);
		return "messages-sent";

	}

	/** Plain text from the form becomes safe paragraphs; blank lines split them. */
	static String paragraphs(String body) {
		List<String> out = new ArrayList<>();
		for (String para : body.trim().split("\\r?\\n\\s*\\r?\\n"))
			out.add("<p>" + MailService.esc(para.trim()).replaceAll("\\r?\\n", "<br>") + "</p>");
		return String.join("", out);
	}
}
