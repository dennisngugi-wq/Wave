package ddd.wave.controller;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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

import ddd.wave.entity.UserNotice;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.EmailTemplates;
import ddd.wave.service.Inbox;
import ddd.wave.service.MailService;
import ddd.wave.service.ReportScope;

/**
 * A QA result for a whole project, task or subtask (admins, super admin, project managers): a quality score and a
 * message, delivered to the WAVE Messages of the people chosen (members, supervisors, project managers, admins and/or
 * named people) and, if asked, by email.
 */
@Controller
public class QaResultController {

	public record Target(String key, String label, int people) {
	}

	public record Person(long id, String label) {
	}

	private final ReportScope scope;
	private final JdbcTemplate jdbc;
	private final UserRepository users;
	private final Inbox inbox;
	private final MailService mail;
	private final EmailTemplates templates;

	public QaResultController(ReportScope scope, JdbcTemplate jdbc, UserRepository users, Inbox inbox, MailService mail,
			EmailTemplates templates) {
		this.scope = scope;
		this.jdbc = jdbc;
		this.users = users;
		this.inbox = inbox;
		this.mail = mail;
		this.templates = templates;
	}

	private static boolean allowed(Authentication auth) {
		return auth.getAuthorities().stream().map(a -> a.getAuthority())
				.anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_SUPERADMIN") || a.equals("ROLE_MANAGER"));
	}

	/** key ("p:CODE|NAME", "t:ID", "s:ID") to label and the subtask/task ids it covers, from what this person may see. */
	private record Scope(String label, Set<Long> subtasks, Set<Long> tasks, Set<String> offices) {
	}

	private Map<String, Scope> scopes(Authentication auth) {
		var layout = scope.layoutFor(auth);
		Map<String, Scope> out = new LinkedHashMap<>();
		layout.tree().forEach((p, tasks) -> {
			if (ReportScope.DOWNTIME_CODE.equals(p.code())) return;
			String pLabel = (p.code() == null || p.code().isBlank() ? "" : p.code() + " ") + p.name();
			String office = layout.officeByCode().get(p.code());
			Scope ps = out.computeIfAbsent("p:" + p.code() + "|" + p.name(), k -> new Scope(pLabel, new LinkedHashSet<>(), new LinkedHashSet<>(), new LinkedHashSet<>()));
			if (office != null) ps.offices().add(office);
			tasks.forEach((t, rows) -> {
				Scope ts = out.computeIfAbsent("t:" + t.id(), k -> new Scope(pLabel + " › " + t.name(), new LinkedHashSet<>(), new LinkedHashSet<>(), new LinkedHashSet<>()));
				if (office != null) ts.offices().add(office);
				ps.tasks().add(t.id());
				ts.tasks().add(t.id());
				for (var r : rows) {
					ps.subtasks().add(r.subtaskId());
					ts.subtasks().add(r.subtaskId());
					Scope ss = out.computeIfAbsent("s:" + r.subtaskId(), k -> new Scope(pLabel + " › " + t.name() + " › " + r.subtaskName(),
							new LinkedHashSet<>(), new LinkedHashSet<>(), new LinkedHashSet<>()));
					ss.subtasks().add(r.subtaskId());
					ss.tasks().add(t.id());
					if (office != null) ss.offices().add(office);
				}
			});
		});
		return out;
	}

	private static String in(Set<Long> ids) {
		return ids.isEmpty() ? "-1" : ids.stream().map(String::valueOf).collect(Collectors.joining(","));
	}

	@GetMapping("/qa/send-result")
	public String page(Authentication auth, Model model) throws Exception {
		if (!allowed(auth)) return "redirect:/qa";
		Map<String, Scope> all = scopes(auth);
		Map<String, List<Target>> byLevel = new LinkedHashMap<>();
		for (String lvl : List.of("p", "t", "s")) byLevel.put(lvl, new ArrayList<>());
		all.forEach((k, s) -> byLevel.get(k.substring(0, 1)).add(new Target(k, s.label(), s.subtasks().size())));
		byLevel.values().forEach(l -> l.sort((a, b) -> a.label().compareToIgnoreCase(b.label())));
		model.addAttribute("targetsJson", new ObjectMapper().writeValueAsString(byLevel).replace("</", "<\\/"));
		model.addAttribute("people", jdbc.query("select id, full_name, username, user_type from user where is_active and not archived order by full_name",
				(rs, i) -> new Person(rs.getLong(1), rs.getString(2) + " · " + rs.getString(3) + " · " + label(rs.getString(4)))));
		model.addAttribute("mailOn", mail.isEnabled());
		return "qa-send-result";
	}

	private static String label(String type) {
		return switch (String.valueOf(type)) {
		case "ProjectManager" -> "Project manager";
		case "SolutionsManager" -> "Solutions manager";
		case "SuperAdmin" -> "Super admin";
		default -> String.valueOf(type);
		};
	}

	@PostMapping("/qa/send-result")
	@Transactional
	public String send(@RequestParam String target, @RequestParam(required = false) Integer score,
			@RequestParam(required = false) String subject, @RequestParam String message,
			@RequestParam(required = false) List<String> groups, @RequestParam(required = false) List<Long> people,
			@RequestParam(defaultValue = "false") boolean email, Authentication auth, RedirectAttributes ra) {
		if (!allowed(auth)) return "redirect:/qa";
		Scope s = scopes(auth).get(target);
		String problem = s == null ? "Pick the project, task or subtask this QA result is about."
				: score != null && (score < 0 || score > 100) ? "The QA score must be between 0 and 100."
				: message == null || message.isBlank() ? "Write the message." : null;
		if (problem != null) {
			ra.addFlashAttribute("qrError", problem);
			return "redirect:/qa/send-result";
		}
		Set<String> g = groups == null ? Set.of() : new LinkedHashSet<>(groups);
		Set<Long> to = new LinkedHashSet<>();
		String active = " and u.is_active and not u.archived";
		if (g.contains("members"))
			to.addAll(jdbc.queryForList("select distinct u.id from subtask_employee x join user u on u.id = x.employee_id where x.subtask_id in ("
					+ in(s.subtasks()) + ")" + active, Long.class));
		if (g.contains("supervisors"))
			to.addAll(jdbc.queryForList("select distinct u.id from supervisor_subtask x join user u on u.id = x.supervisor_id where x.subtask_id in ("
					+ in(s.subtasks()) + ") and u.username <> 'DddDefaultSupervisor'" + active, Long.class));
		if (g.contains("managers"))
			to.addAll(jdbc.queryForList("select distinct u.id from project_manager_task x join user u on u.id = x.project_manager_id where x.task_id in ("
					+ in(s.tasks()) + ") and u.username <> 'DddDefaultPm'" + active, Long.class));
		if (g.contains("admins")) {
			// Admins of every office, and location admins of this work's office.
			String offices = s.offices().isEmpty() ? "''" : s.offices().stream().map(o -> "'" + o.replace("'", "") + "'").collect(Collectors.joining(","));
			to.addAll(jdbc.queryForList("select distinct u.id from user u join user_roles ur on ur.user_id = u.id join role r on r.id = ur.role_id "
					+ "where r.name in ('ROLE_ADMIN', 'ROLE_SUPERADMIN') and (u.office is null or u.office in (" + offices + "))" + active, Long.class));
		}
		if (people != null) to.addAll(people);
		var me = users.findByUsername(auth.getName()).orElse(null);
		if (me != null) to.remove(me.getId());
		if (to.isEmpty()) {
			ra.addFlashAttribute("qrError", "Nobody to send it to: tick who should get it, or add people by name.");
			return "redirect:/qa/send-result";
		}

		String what = s.label();
		String title = subject != null && !subject.isBlank() ? subject.trim()
				: "Quality result for " + (what.contains(" › ") ? what.substring(what.lastIndexOf(" › ") + 3) : what);
		String text = message.trim(); // the score and the work it is for show on the score card
		String batch = MailService.newBatch();
		String myName = me == null ? auth.getName() : me.getFullName();
		String myEmail = me == null ? null : me.getEmail();
		int posted = 0, emailed = 0, noEmail = 0;
		for (var u : users.findAllById(to)) {
			if (!u.isActive() || u.isArchived()) continue;
			boolean canMail = email && u.getEmail() != null && u.getEmail().contains("@");
			var note = inbox.post(u.getId(), UserNotice.QA, title, text, score, what, me, canMail && mail.isEnabled());
			inbox.details(note, "For", what, "Date", java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy")));
			if (note != null) posted++; // staff only; employees hear by email
			if (!email) continue;
			if (!canMail) { noEmail++; continue; }
			StringBuilder b = new StringBuilder();
			b.append("<h1 style=\"margin:0 0 20px;font-size:22px;line-height:1.3;font-weight:700;color:#1f2a44\">").append(MailService.esc(title)).append("</h1>");
			b.append(EmailTemplates.text(templates.greeting(), Map.of("name", EmailTemplates.displayName(u.getFullName(), u.getEmail()))));
			List<String[]> facts = new ArrayList<>();
			facts.add(new String[] { "For", what });
			if (score != null) facts.add(new String[] { "QA score", score + "%" });
			facts.add(new String[] { "Date", java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy")) });
			b.append(MailService.facts(facts.toArray(new String[0][])));
			b.append("<div style=\"margin-top:18px\">").append(EmailTemplates.text(message.trim(), Map.of("name", EmailTemplates.displayName(u.getFullName(), u.getEmail())))).append("</div>");
			b.append("<div style=\"margin-top:26px\">").append(EmailTemplates.text("Kind regards,\n" + myName, Map.of())).append("</div>");
			mail.send(new MailService.Outgoing(u.getEmail(), u.getFullName(), title, b.toString(), myEmail, "qa-result", batch, auth.getName()));
			emailed++;
		}
		String n = posted + (posted == 1 ? " person" : " people");
		ra.addFlashAttribute("waveNotice", "QA result sent." + (posted > 0 ? " It is in the WAVE Messages of " + n + "." : "")
				+ (email ? (mail.isEnabled() ? " " + emailed + " emailed." : " Email is switched off, so no email left WAVE.") : "")
				+ (noEmail > 0 ? " " + noEmail + " had no email address." : ""));
		return emailed > 0 ? "redirect:/messages/sent/" + batch : "redirect:/qa/send-result";
	}
}
