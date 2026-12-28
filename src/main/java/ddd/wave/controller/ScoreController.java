package ddd.wave.controller;

import java.security.Principal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.PerformanceScore;
import ddd.wave.entity.User;
import ddd.wave.entity.UserNotice;
import ddd.wave.repo.PerformanceScoreRepository;
import ddd.wave.repo.UserRepository;
import ddd.wave.service.Inbox;
import ddd.wave.service.SupervisorScope;
import jakarta.servlet.http.HttpServletRequest;

/**
 * AC and QA scores. Project managers score the people on the projects they manage, supervisors the people on the work
 * they supervise. Admins can look. Each person receives their own score as a message from whoever gave it.
 */
@Controller
public class ScoreController {

	public record Choice(Long id, String name) {
	}

	public record Person(Long id, String staffId, String name, Integer ac, Integer qa, String comment, String scoredBy) {
	}

	private final PerformanceScoreRepository scores;
	private final SupervisorScope scope;
	private final JdbcTemplate jdbc;
	private final Inbox inbox;
	private final UserRepository users;

	public ScoreController(PerformanceScoreRepository scores, SupervisorScope scope, JdbcTemplate jdbc, Inbox inbox,
			UserRepository users) {
		this.inbox = inbox;
		this.users = users;
		this.scores = scores;
		this.scope = scope;
		this.jdbc = jdbc;
	}

	private static boolean admin(HttpServletRequest r) {
		return r.isUserInRole("ADMIN") || r.isUserInRole("SUPERADMIN");
	}

	private static boolean scorer(HttpServletRequest r) {
		return r.isUserInRole("MANAGER") || r.isUserInRole("SUPERVISOR");
	}

	private static String ids(java.util.Collection<Long> c) {
		return c.isEmpty() ? "-1" : c.stream().map(String::valueOf).collect(Collectors.joining(","));
	}

	private List<Long> supervised(String username) {
		return scope.subtasksOf(username).stream().map(s -> s.getId()).toList();
	}

	/** Projects the viewer may score (or, for an admin, look at). */
	private List<Choice> projects(String username, HttpServletRequest r) {
		String where;
		if (admin(r)) {
			where = "1=1";
		} else {
			List<String> parts = new ArrayList<>();
			if (r.isUserInRole("MANAGER")) {
				parts.add("p.id in (select tp.project_id from task_project tp join project_manager_task pm on pm.task_id = tp.task_id "
						+ "join `user` u on u.id = pm.project_manager_id where u.username = ?)");
			}
			if (r.isUserInRole("SUPERVISOR")) {
				parts.add("p.id in (select tp.project_id from task_project tp join task_subtask ts on ts.task_id = tp.task_id where ts.subtask_id in ("
						+ ids(supervised(username)) + "))");
			}
			if (parts.isEmpty()) return List.of();
			where = "(" + String.join(" or ", parts) + ")";
		}
		Object[] args = !admin(r) && r.isUserInRole("MANAGER") ? new Object[] { username } : new Object[0];
		return jdbc.query("select p.id, concat_ws(' ', nullif(p.project_code,''), p.project_name) from project p where p.archived = 0 and " + where
				+ " order by p.project_code, p.project_name", (rs, i) -> new Choice(rs.getLong(1), rs.getString(2)), args);
	}

	/** People on a project: assigned to the whole project, or to a subtask in it. */
	private List<Person> people(Long projectId, String month) {
		Map<Long, PerformanceScore> have = scores.findByProjectIdAndScoreMonth(projectId, month).stream()
				.collect(Collectors.toMap(PerformanceScore::getEmployeeId, s -> s));
		return jdbc.query("select u.id, u.username, u.full_name from `user` u where u.user_type = 'Employee' and u.archived = 0 and u.id in ("
				+ "select employee_id from project_assignment where project_id = ? union "
				+ "select se.employee_id from subtask_employee se join task_subtask ts on ts.subtask_id = se.subtask_id "
				+ "join task_project tp on tp.task_id = ts.task_id where tp.project_id = ? union "
				+ "select employee_id from productivity where project_id = ? and date_format(date, '%Y-%m') = ?) order by u.full_name",
				(rs, i) -> {
					PerformanceScore s = have.get(rs.getLong(1));
					return new Person(rs.getLong(1), rs.getString(2), rs.getString(3), s == null ? null : s.getAcScore(),
							s == null ? null : s.getQaScore(), s == null ? "" : s.getComment(), s == null ? "" : s.getScoredBy());
				}, projectId, projectId, projectId, month);
	}

	private static String month(String m) {
		try {
			YearMonth y = YearMonth.parse(m);
			return y.isAfter(YearMonth.now()) ? YearMonth.now().toString() : y.toString();
		} catch (RuntimeException e) {
			return YearMonth.now().toString();
		}
	}

	@GetMapping("/scores")
	@Transactional(readOnly = true)
	public String page(@RequestParam(required = false) Long projectId, @RequestParam(required = false) String period,
			Principal who, HttpServletRequest request, Model model) {
		String m = month(period);
		if (!admin(request) && !scorer(request)) return "redirect:/inbox";
		List<Choice> projects = projects(who.getName(), request);
		Long chosen = projects.stream().anyMatch(c -> c.id().equals(projectId)) ? projectId : null;
		model.addAttribute("canScore", scorer(request));
		model.addAttribute("projects", projects);
		model.addAttribute("projectId", chosen);
		model.addAttribute("period", m);
		model.addAttribute("thisMonth", YearMonth.now().toString());
		model.addAttribute("people", chosen == null ? List.of() : people(chosen, m));
		return "scores";
	}

	private static Integer score(String raw) {
		if (raw == null || raw.isBlank()) return null;
		try {
			int v = Integer.parseInt(raw.trim());
			return v >= 0 && v <= 100 ? v : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	@PostMapping("/scores")
	@Transactional
	public String save(@RequestParam Long projectId, @RequestParam String period, @RequestParam Map<String, String> form,
			Principal who, HttpServletRequest request, RedirectAttributes ra) {
		String m = month(period);
		ra.addAttribute("projectId", projectId);
		ra.addAttribute("period", m);
		boolean mayScore = scorer(request) && projects(who.getName(), request).stream().anyMatch(c -> c.id().equals(projectId));
		if (!mayScore) {
			ra.addFlashAttribute("waveNotice", "Only the project manager or a supervisor of this work can score it.");
			ra.addFlashAttribute("waveNoticeType", "error");
			return "redirect:/scores";
		}
		int saved = 0, bad = 0;
		User from = users.findByUsername(who.getName()).orElse(null);
		String project = projects(who.getName(), request).stream().filter(c -> c.id().equals(projectId)).findFirst().get().name();
		String monthName = YearMonth.parse(m).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
		for (Person p : people(projectId, m)) {
			if (p.staffId().equals(who.getName())) continue; // nobody scores themselves
			Integer ac = score(form.get("ac_" + p.id())), qa = score(form.get("qa_" + p.id()));
			String comment = form.getOrDefault("note_" + p.id(), "").trim();
			if (comment.length() > 300) comment = comment.substring(0, 300);
			if (Integer.valueOf(-1).equals(ac) || Integer.valueOf(-1).equals(qa)) {
				bad++;
				continue;
			}
			PerformanceScore s = scores.findByEmployeeIdAndProjectIdAndScoreMonth(p.id(), projectId, m).orElse(null);
			if (s == null && ac == null && qa == null && comment.isEmpty()) continue;
			if (s != null && java.util.Objects.equals(s.getAcScore(), ac) && java.util.Objects.equals(s.getQaScore(), qa)
					&& comment.equals(s.getComment() == null ? "" : s.getComment())) continue;
			if (s == null) {
				s = new PerformanceScore();
				s.setEmployeeId(p.id());
				s.setProjectId(projectId);
				s.setScoreMonth(m);
			}
			s.setAcScore(ac);
			s.setQaScore(qa);
			s.setComment(comment);
			s.setScoredBy(who.getName());
			s.setScoredAt(LocalDateTime.now());
			scores.save(s);
			saved++;
			if (ac != null || qa != null || !comment.isEmpty()) {
				inbox.details(inbox.post(p.id(), UserNotice.SCORE, "Scores for " + monthName, comment, null, null, from, false),
						"Project", project, "AC", ac == null ? "" : String.valueOf(ac), "QA", qa == null ? "" : String.valueOf(qa));
			}
		}
		ra.addFlashAttribute("waveNotice", bad > 0 ? saved + " sent. " + bad + " skipped: scores are whole numbers from 0 to 100."
				: saved == 0 ? "Nothing changed." : "Scores sent to " + saved + (saved == 1 ? " person." : " people."));
		ra.addFlashAttribute("waveNoticeType", bad > 0 ? "error" : "success");
		return "redirect:/scores";
	}
}
