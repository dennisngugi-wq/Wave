package ddd.wave.controller;

import java.security.Principal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.QaNote;
import ddd.wave.entity.Subtask;
import ddd.wave.entity.User;
import ddd.wave.repo.QaNoteRepository;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.MailService;
import ddd.wave.service.ReportScope;
import ddd.wave.service.QaService.Row;

/**
 * QA: people working below the subtask's average (or its target) in a period, for the subtasks the viewer may see.
 * Admins, managers and supervisors log a follow-up on each, can tell the employee by email, and send the list to the
 * subtask's supervisors.
 */
@Controller
public class QaController {

	public static final List<String> ACTIONS = List.of("Coaching session", "Retraining", "Check their entries",
			"Verbal warning", "Written warning", "Tool or data issue", "No action needed");

	private final ReportScope scope;
	private final JdbcTemplate jdbc;
	private final SubtaskRepository subtasks;
	private final UserRepository users;
	private final QaNoteRepository notes;
	private final MailService mail;
	private final ddd.wave.service.EmailTemplates templates;
	private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH);
	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.Inbox inbox;
	private final ddd.wave.service.QaService qa;

	public QaController(ReportScope scope, JdbcTemplate jdbc, SubtaskRepository subtasks, UserRepository users,
			QaNoteRepository notes, MailService mail, ddd.wave.service.QaService qa, ddd.wave.service.EmailTemplates templates) {
		this.templates = templates;
		this.qa = qa;
		this.scope = scope;
		this.jdbc = jdbc;
		this.subtasks = subtasks;
		this.users = users;
		this.notes = notes;
		this.mail = mail;
	}


	private static LocalDate[] period(String range, LocalDate from, LocalDate to) {
		LocalDate t = LocalDate.now();
		return switch (range == null ? "month" : range) {
		case "week" -> new LocalDate[] { t.with(DayOfWeek.MONDAY), t };
		case "last-month" -> new LocalDate[] { t.minusMonths(1).withDayOfMonth(1), t.withDayOfMonth(1).minusDays(1) };
		case "custom" -> from != null && to != null && !to.isBefore(from) ? new LocalDate[] { from, to }
				: new LocalDate[] { t.withDayOfMonth(1), t };
		default -> new LocalDate[] { t.withDayOfMonth(1), t };
		};
	}

	/** Everyone measured on the viewer's subtasks in the period, with the subtask average. */
	private List<Row> rows(Authentication auth, LocalDate from, LocalDate to, int minMinutes) {
		var layout = scope.layoutFor(auth);
		Map<Long, String> projectOf = new HashMap<>();
		layout.tree().forEach((p, tasks) -> tasks.values().forEach(l -> l.forEach(r -> projectOf.putIfAbsent(r.subtaskId(),
				ReportScope.DOWNTIME_CODE.equals(p.code()) ? p.name() : p.code() + " " + p.name()))));
		return qa.rows(layout.allowed(), projectOf, from, to, minMinutes);
	}

	private List<ddd.wave.service.QaService.Idle> idle(Authentication auth, LocalDate from, LocalDate to) {
		var layout = scope.layoutFor(auth);
		Map<Long, String> projectOf = new HashMap<>();
		layout.tree().forEach((p, tasks) -> tasks.values().forEach(l -> l.forEach(r -> projectOf.putIfAbsent(r.subtaskId(),
				ReportScope.DOWNTIME_CODE.equals(p.code()) ? p.name() : p.code() + " " + p.name()))));
		return qa.idle(layout.allowed(), projectOf, from, to);
	}

	@GetMapping("/qa")
	public String page(@RequestParam(required = false) String range, @RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to, @RequestParam(defaultValue = "target") String show,
			@RequestParam(defaultValue = "60") int minMinutes, @RequestParam(defaultValue = "speed") String view,
			Authentication auth, Model model) {
		LocalDate[] p = period(range, from, to);
		boolean idleView = "idle".equals(view);
		List<ddd.wave.service.QaService.Idle> idle = idle(auth, p[0], p[1]);
		model.addAttribute("view", idleView ? "idle" : "speed");
		model.addAttribute("idle", idle);
		List<Row> all = rows(auth, p[0], p[1], Math.max(0, minMinutes));
		List<Row> shown = all.stream().filter(r -> switch (show) {
		case "target" -> r.belowTarget();
		case "either" -> r.belowAverage() || r.belowTarget();
		case "all" -> true;
		default -> r.belowAverage();
		}).toList();
		Set<Long> subIds = scope.layoutFor(auth).allowed();
		model.addAttribute("rows", shown);
		model.addAttribute("measured", all.size());
		model.addAttribute("range", range == null ? "month" : range);
		model.addAttribute("from", p[0]);
		model.addAttribute("to", p[1]);
		model.addAttribute("show", show);
		model.addAttribute("minMinutes", minMinutes);
		model.addAttribute("actions", ACTIONS);
		model.addAttribute("notes", subIds.isEmpty() ? List.of() : notes.findBySubtaskIdInOrderByCreatedAtDesc(subIds).stream().limit(100).toList());
		model.addAttribute("scopeLabel", scope.layoutFor(auth).scopeLabel());
		model.addAttribute("mailOn", mail.isEnabled());
		return "qa";
	}

	@PostMapping("/qa/respond")
	public String respond(@RequestParam Long employeeId, @RequestParam Long subtaskId, @RequestParam LocalDate from,
			@RequestParam LocalDate to, @RequestParam String action, @RequestParam(required = false) String comment,
			@RequestParam(defaultValue = "false") boolean tell, @RequestParam(required = false) String back,
			@RequestParam(required = false) Integer score, Authentication auth, RedirectAttributes ra) {
		if (score != null && (score < 0 || score > 100)) {
			ra.addFlashAttribute("qaError", "The QA score must be between 0 and 100.");
			return "redirect:/qa" + (back == null || !back.startsWith("?") ? "" : back);
		}
		String home = "redirect:/qa" + (back == null || !back.startsWith("?") ? "" : back);
		if (!scope.layoutFor(auth).allowed().contains(subtaskId) || !ACTIONS.contains(action)) {
			ra.addFlashAttribute("qaError", "You cannot follow up on that subtask.");
			return home;
		}
		var row = rows(auth, from, to, 0).stream().filter(r -> r.employeeId().equals(employeeId) && r.subtaskId().equals(subtaskId))
				.findFirst().orElse(null);
		if (row == null) { // no entries at all in the period: a follow-up with nothing measured
			row = idle(auth, from, to).stream().filter(r -> r.employeeId().equals(employeeId) && r.subtaskId().equals(subtaskId))
					.findFirst().map(i -> new Row(i.employeeId(), i.staffId(), i.name(), i.subtaskId(), i.subtask(), i.project(), 0, 0, 0, 0,
							0, 0, "-", false, false, i.followUps(), i.lastAction(), i.open()))
					.orElse(null);
		}
		User me = users.findByUsername(auth.getName()).orElse(null);
		User emp = users.findById(employeeId).orElse(null);
		if (row == null || me == null || emp == null) {
			ra.addFlashAttribute("qaError", "That person has no measured work on this subtask in the period.");
			return home;
		}
		QaNote n = new QaNote();
		n.setEmployeeId(employeeId);
		n.setEmployeeName(emp.getFullName());
		n.setSubtaskId(subtaskId);
		n.setSubtaskName(row.subtask());
		n.setPeriodFrom(from);
		n.setPeriodTo(to);
		n.setPerHour(row.perHour());
		n.setAveragePerHour(row.average());
		n.setTarget(row.target());
		n.setAction(action);
		n.setComment(comment == null || comment.isBlank() ? null : comment.trim());
		n.setAuthor(me.getUsername());
		n.setAuthorName(me.getFullName());
		n.setCreatedAt(LocalDateTime.now());
		n.setStatus("No action needed".equals(action) ? "RESOLVED" : "OPEN");
		n.setEmployeeTold(tell);
		notes.save(n);
		// Always in their WAVE Messages (and bell); by email only when asked.
		// The figures go in the facts grid; the body is the supervisor's own words.
		String note = n.getComment() != null ? n.getComment()
				: row.minutes() > 0 ? "Please look at your speed on " + row.subtask() + " and talk to me if anything slows you down."
						: "No work was recorded on " + row.subtask() + " in this period. Please let me know if you worked on it.";
		var posted = inbox.post(employeeId, ddd.wave.entity.UserNotice.QA,
				(score != null ? "Quality result for " : "Quality follow-up on ") + row.subtask(), note, score, row.subtask(), me,
				tell && mail.isEnabled());
		inbox.details(posted, "Subtask", row.subtask(), "Period", from.format(DAY) + " – " + to.format(DAY),
				"Your speed", row.minutes() > 0 ? row.perHour() + " units / hour" : "No work recorded",
				"Target", row.target() > 0 ? row.target() + " units / hour" : null,
				"Next step", action);
		if (tell) {
			java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
			v.put("subtask", row.subtask());
			v.put("from", from.format(DAY));
			v.put("to", to.format(DAY));
			v.put("perHour", String.valueOf(row.perHour()));
			v.put("average", String.valueOf(row.average()));
			v.put("target", row.target() > 0 ? String.valueOf(row.target()) : "not set");
			v.put("action", action);
			v.put("comment", (score != null ? "QA score: " + score + "%. " : "") + (n.getComment() == null ? "" : n.getComment()));
			v.put("supervisor", me.getFullName());
			var r = templates.render("qa-followup", emp.getFullName(), emp.getEmail(), v, null, null, null,
					"Kind regards,\n" + me.getFullName());
			mail.send(MailService.Outgoing.of(emp.getEmail(), emp.getFullName(), r, "qa-followup").replyTo(me.getEmail()));
		}
		ra.addFlashAttribute("qaNotice", "Follow-up saved for " + emp.getFullName() + ": " + action + (score != null ? ", QA score " + score + "%" : "") + ". It is in their WAVE Messages."
				+ (tell ? (mail.isEnabled() ? " They were emailed." : " (Email is off, so they were not emailed.)") : ""));
		return home;
	}

	@PostMapping("/qa/notes/{id}/resolve")
	public String resolve(@PathVariable Long id, Authentication auth, RedirectAttributes ra) {
		notes.findById(id).filter(n -> scope.layoutFor(auth).allowed().contains(n.getSubtaskId())).ifPresent(n -> {
			n.setStatus("RESOLVED");
			n.setResolvedAt(LocalDateTime.now());
			n.setResolvedByName(users.findByUsername(auth.getName()).map(User::getFullName).orElse(auth.getName()));
			notes.save(n);
			ra.addFlashAttribute("qaNotice", "Follow-up for " + n.getEmployeeName() + " is marked resolved.");
		});
		return "redirect:/qa";
	}

	/** Emails each subtask's supervisors the people below average on it. */
	@PostMapping("/qa/send")
	public String send(@RequestParam LocalDate from, @RequestParam LocalDate to, Authentication auth, Principal principal,
			RedirectAttributes ra) {
		var below = rows(auth, from, to, 60).stream().filter(Row::belowAverage).collect(Collectors.groupingBy(Row::subtaskId));
		int mails = 0;
		for (var e : below.entrySet()) {
			Subtask s = subtasks.findById(e.getKey()).orElse(null);
			if (s == null) continue;
			StringBuilder b = new StringBuilder(MailService.grid(new String[] { "Name", "Units/hr", "Team average", "Target" }, 1,
					e.getValue().stream().map(r -> new String[] { r.name(), String.valueOf(r.perHour()), String.valueOf(r.average()),
							r.target() > 0 ? String.valueOf(r.target()) : "-" }).toList(),
					new String[] { "font-weight:600;", "color:#c0392b;font-weight:700;", null, null }));
			java.util.Map<String, String> v = new java.util.LinkedHashMap<>();
			v.put("count", String.valueOf(e.getValue().size()));
			v.put("subtask", s.getSubtaskName().trim());
			v.put("from", from.format(DAY));
			v.put("to", to.format(DAY));
			for (var sup : s.getSupervisors()) {
				if (sup.isActive() && !sup.isArchived()) {
					var rendered = templates.render("qa-report", sup.getFullName(), sup.getEmail(), v, b.toString(), mail.link("/qa"), null, null);
					mail.send(MailService.Outgoing.of(sup.getEmail(), sup.getFullName(), rendered, "qa-report"));
					mails++;
				}
			}
		}
		ra.addFlashAttribute(below.isEmpty() || mails == 0 ? "qaError" : "qaNotice", below.isEmpty() ? "Nobody is below the average in this period."
				: mails == 0 ? "These subtasks have no active supervisor to send the QA report to. Add supervisors on the subtask first."
				: mail.isEnabled() ? "QA report sent: " + mails + " email(s) to the supervisors of " + below.size() + " subtask(s)."
				: "Email is off, so the QA report was not sent (" + mails + " email(s) would have gone).");
		return "redirect:/qa?range=custom&from=" + from + "&to=" + to;
	}
}
