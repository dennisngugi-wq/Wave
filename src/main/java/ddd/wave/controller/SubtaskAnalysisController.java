package ddd.wave.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.fasterxml.jackson.databind.ObjectMapper;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.SubtaskRepository;
import ddd.wave.service.SupervisorScope;

/** One subtask, one period: how the team is doing against target, day by day and person by person. */
@Controller
public class SubtaskAnalysisController {

	private final JdbcTemplate jdbc;
	private final SubtaskRepository subtasks;
	private final SupervisorScope scope;

	public SubtaskAnalysisController(JdbcTemplate jdbc, SubtaskRepository subtasks, SupervisorScope scope) {
		this.jdbc = jdbc;
		this.subtasks = subtasks;
		this.scope = scope;
	}

	public record Person(long id, String name, String staffId, long days, long entries, long minutes, long units,
			Double perHour, Integer ofTarget, String status, LocalDate last) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	@GetMapping("/supervisor/view-subtask-dashboard/{id}")
	@Transactional(readOnly = true)
	public String analysis(@PathVariable Long id, @RequestParam(required = false) String range,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
			Authentication auth, Model model, RedirectAttributes ra) throws Exception {
		Subtask s = subtasks.findById(id).orElse(null);
		if (s == null || !(PersonReportController.seesEveryone(auth) || scope.oversees(auth.getName(), id))) {
			ra.addFlashAttribute("waveNotice", s == null ? "That subtask no longer exists." : "You do not supervise this subtask.");
			return "redirect:/supervisor/my-subtasks";
		}
		LocalDate today = LocalDate.now();
		String r = range == null ? "7days" : range;
		switch (r) {
		case "week" -> { from = today.with(DayOfWeek.MONDAY); to = today; }
		case "month" -> { from = today.withDayOfMonth(1); to = today; }
		case "last-month" -> { YearMonth m = YearMonth.from(today).minusMonths(1); from = m.atDay(1); to = m.atEndOfMonth(); }
		case "custom" -> {
			if (from == null) from = today.minusDays(6);
			if (to == null) to = today;
			if (from.isAfter(to)) { LocalDate t = from; from = to; to = t; }
			if (from.plusDays(366).isBefore(to)) from = to.minusDays(366);
		}
		default -> { r = "7days"; from = today.minusDays(6); to = today; }
		}

		Long periodUnits = jdbc.queryForObject("select coalesce(sum(units_completed),0) from productivity where subtask_id = ? and date between ? and ?",
				Long.class, s.getId(), from, to);
		boolean measured = s.isMeasured(periodUnits == null ? 0 : periodUnits);
		int target = s.getTargetProductivity();

		// Per person
		Map<Long, Person> byId = new LinkedHashMap<>();
		List<Map<String, Object>> rows = jdbc.queryForList("select x.employee_id id, u.full_name, u.username, count(distinct x.date) days, "
				+ "count(*) n, coalesce(sum(x.duration),0) dur, coalesce(sum(x.units_completed),0) units, max(x.date) last "
				+ "from productivity x join user u on u.id = x.employee_id where x.subtask_id = ? and x.date between ? and ? "
				+ "group by x.employee_id, u.full_name, u.username", id, from, to);
		long tMin = 0, tUnits = 0, tEntries = 0;
		int below = 0, onTarget = 0;
		for (var row : rows) {
			long m = ((Number) row.get("dur")).longValue() / 60_000_000_000L, u = ((Number) row.get("units")).longValue();
			Double ph = measured && m > 0 ? Math.round(u * 600.0 / m) / 10.0 : null;
			Integer pct = ph != null && target > 0 ? (int) Math.round(ph * 100 / target) : null;
			String status = pct == null ? "none" : pct >= 100 ? "above" : pct >= 80 ? "near" : "below";
			if ("below".equals(status)) below++;
			if ("above".equals(status)) onTarget++;
			long pid = ((Number) row.get("id")).longValue();
			byId.put(pid, new Person(pid, String.valueOf(row.get("full_name")).trim(), String.valueOf(row.get("username")),
					((Number) row.get("days")).longValue(), ((Number) row.get("n")).longValue(), m, u, ph, pct, status,
					row.get("last") == null ? null : ((java.sql.Date) row.get("last")).toLocalDate()));
			tMin += m;
			tUnits += u;
			tEntries += ((Number) row.get("n")).longValue();
		}
		List<Person> people = new ArrayList<>(byId.values());
		people.sort((a, b) -> {
			if (a.perHour() != null && b.perHour() != null) return Double.compare(b.perHour(), a.perHour());
			return Long.compare(b.minutes(), a.minutes());
		});
		// Assigned, active, but nothing in the period
		List<Map<String, Object>> idle = jdbc.queryForList("select u.id, u.full_name, u.username from subtask_employee se "
				+ "join user u on u.id = se.employee_id where se.subtask_id = ? and u.is_active = 1 and coalesce(u.archived,0) = 0 "
				+ "order by u.full_name", id);
		idle.removeIf(m -> byId.containsKey(((Number) m.get("id")).longValue()));
		long assigned = jdbc.queryForObject("select count(*) from subtask_employee se join user u on u.id = se.employee_id "
				+ "where se.subtask_id = ? and u.is_active = 1 and coalesce(u.archived,0) = 0", Long.class, id);

		// Per day
		Map<LocalDate, long[]> days = new LinkedHashMap<>();
		for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) days.put(d, new long[3]);
		for (var row : jdbc.queryForList("select x.date d, coalesce(sum(x.duration),0) dur, coalesce(sum(x.units_completed),0) units, "
				+ "count(distinct x.employee_id) people from productivity x where x.subtask_id = ? and x.date between ? and ? group by x.date",
				id, from, to)) {
			long[] v = days.get(((java.sql.Date) row.get("d")).toLocalDate());
			if (v == null) continue;
			v[0] = ((Number) row.get("dur")).longValue() / 60_000_000_000L;
			v[1] = ((Number) row.get("units")).longValue();
			v[2] = ((Number) row.get("people")).longValue();
		}
		List<String> labels = new ArrayList<>();
		List<Object> dHours = new ArrayList<>(), dUnits = new ArrayList<>(), dRate = new ArrayList<>(), dPeople = new ArrayList<>();
		var fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM");
		days.forEach((d, v) -> {
			labels.add(d.format(fmt));
			dHours.add(Math.round(v[0] / 6.0) / 10.0);
			dUnits.add(v[1]);
			dRate.add(measured && v[0] > 0 ? Math.round(v[1] * 600.0 / v[0]) / 10.0 : null);
			dPeople.add(v[2]);
		});
		Map<String, Object> chart = new HashMap<>();
		chart.put("labels", labels);
		chart.put("hours", dHours);
		chart.put("units", dUnits);
		chart.put("rate", dRate);
		chart.put("people", dPeople);
		chart.put("target", target);
		chart.put("measured", measured);
		chart.put("names", people.stream().map(Person::name).toList());
		chart.put("personRate", people.stream().map(p -> measured ? p.perHour() : Math.round(p.minutes() / 6.0) / 10.0).toList());

		// Where it sits
		String project = "", task = "";
		for (var t : s.getTasks()) {
			if (CompanyActivity.isSharedDowntimeTask(t.getTaskName())) continue;
			task = t.getTaskName();
			var p = t.getProjects().stream().findFirst().orElse(null);
			if (p != null) project = CompanyActivity.projectLabel(p);
			break;
		}
		Double teamRate = measured && tMin > 0 ? Math.round(tUnits * 600.0 / tMin) / 10.0 : null;
		model.addAttribute("s", s);
		model.addAttribute("project", project);
		model.addAttribute("task", task);
		model.addAttribute("measured", measured);
		model.addAttribute("target", target);
		model.addAttribute("range", r);
		model.addAttribute("from", from);
		model.addAttribute("to", to);
		model.addAttribute("people", people);
		model.addAttribute("idle", idle);
		model.addAttribute("assigned", assigned);
		model.addAttribute("active", people.size());
		model.addAttribute("time", tMin / 60 + "h " + String.format("%02d", tMin % 60) + "m");
		model.addAttribute("avgDay", people.isEmpty() ? "-" : String.format("%.1fh", tMin / 60.0 / Math.max(1, people.stream().mapToLong(Person::days).sum())));
		model.addAttribute("units", tUnits);
		model.addAttribute("entries", tEntries);
		model.addAttribute("teamRate", teamRate);
		model.addAttribute("teamPct", teamRate != null && target > 0 ? (int) Math.round(teamRate * 100 / target) : null);
		model.addAttribute("below", below);
		model.addAttribute("onTarget", onTarget);
		model.addAttribute("chartJson", new ObjectMapper().writeValueAsString(chart).replace("</", "<\\/"));
		return "subtask-analysis";
	}
}
