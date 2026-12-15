package ddd.wave.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Subtask;
import ddd.wave.service.SupervisorScope.Work;

/**
 * The figures on a supervisor's or manager's home page, for exactly the work they look after (ReportScope): who is
 * working today, who is missing or away, this month's time and output against target, a 14-day trend, the subtasks
 * that need attention and the best performers. One service, one page fragment (fragments/team-dash), so any role's
 * home page can show it.
 */
@Service
public class TeamDashboard {

	public record Kpi(String label, String value, String sub, String icon, String tone, Integer bar, String link) {
	}

	public record Attention(Long id, String name, String project, long people, String rate, int target, Integer percent,
			String time) {
	}

	public record Star(Long id, String name, String subtask, String rate, Integer percent, String time) {
	}

	public record Dash(String scope, String today, List<Kpi> kpis, List<Attention> attention, List<Star> stars,
			List<Star> strugglers, String chartJson, long subtasks, long projects, boolean empty) {
	}

	private final ReportScope scope;
	private final JdbcTemplate jdbc;
	private final ObjectMapper json = new ObjectMapper();

	public TeamDashboard(ReportScope scope, JdbcTemplate jdbc) {
		this.scope = scope;
		this.jdbc = jdbc;
	}

	private static final class Acc {
		long minutes, units, measuredMinutes, entries;
		double expected; // units expected at target for the measured minutes
		Set<Long> people = new HashSet<>();

		Integer percent() {
			return expected > 0 ? (int) Math.round(units_m * 100 / expected) : null;
		}

		String rate() {
			return measuredMinutes > 0 ? String.format("%.1f", units_m * 60.0 / measuredMinutes) : "-";
		}

		double units_m;
	}

	private static String hm(long minutes) {
		return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
	}

	private static String tone(Integer percent) {
		return percent == null ? "" : percent >= 100 ? "good" : percent >= QaService.BELOW ? "warn" : "bad";
	}

	@Transactional(readOnly = true)
	public Dash build(Authentication auth) {
		var layout = scope.layoutFor(auth);
		LocalDate today = LocalDate.now(), monthStart = today.withDayOfMonth(1), trendStart = today.minusDays(13);
		LocalDate from = monthStart.isBefore(trendStart) ? monthStart : trendStart;

		Map<Long, Subtask> subtasks = new LinkedHashMap<>();
		Map<Long, String> projectOf = new HashMap<>();
		Set<Long> projects = new HashSet<>();
		for (Work w : layout.work()) {
			if (CompanyActivity.isSharedDowntimeTask(w.task().getTaskName())) continue;
			subtasks.putIfAbsent(w.subtask().getId(), w.subtask());
			projectOf.putIfAbsent(w.subtask().getId(), CompanyActivity.projectLabel(w.project()));
			projects.add(w.project().getId());
		}
		Set<Long> assigned = new HashSet<>();
		Map<Long, String> names = new HashMap<>();
		for (Subtask s : subtasks.values()) {
			s.getEmployees().stream().filter(e -> e.isActive() && !e.isArchived()).forEach(e -> {
				assigned.add(e.getId());
				names.put(e.getId(), e.getFullName());
			});
		}

		String scopeLabel = layout.scopeLabel();
		String day = today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH));
		if (subtasks.isEmpty()) {
			return new Dash(scopeLabel, day, List.of(), List.of(), List.of(), List.of(), "{}", 0, 0, true);
		}

		String in = subtasks.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
		var rows = jdbc.queryForList("select employee_id e, subtask_id s, date d, coalesce(duration,0) dur, coalesce(units_completed,0) u "
				+ "from productivity where subtask_id in (" + in + ") and date between ? and ?", from, today);

		Set<Long> workingToday = new HashSet<>(), workedThisWeek = new HashSet<>();
		long todayMinutes = 0;
		Acc month = new Acc();
		Map<Long, Acc> bySubtask = new HashMap<>();
		Map<String, Acc> byPerson = new HashMap<>(); // employee/subtask
		Map<LocalDate, Acc> byDay = new LinkedHashMap<>();
		for (LocalDate d = trendStart; !d.isAfter(today); d = d.plusDays(1)) byDay.put(d, new Acc());
		LocalDate weekAgo = today.minusDays(6);

		for (var r : rows) {
			Long emp = ((Number) r.get("e")).longValue(), sid = ((Number) r.get("s")).longValue();
			LocalDate d = ((java.sql.Date) r.get("d")).toLocalDate();
			long min = ((Number) r.get("dur")).longValue() / 60_000_000_000L, u = ((Number) r.get("u")).longValue();
			Subtask s = subtasks.get(sid);
			boolean measured = s.isMeasured(u) && s.getTargetProductivity() > 0;
			if (d.equals(today)) { workingToday.add(emp); todayMinutes += min; }
			if (!d.isBefore(weekAgo)) workedThisWeek.add(emp);
			Acc dayAcc = byDay.get(d);
			if (dayAcc != null) { dayAcc.minutes += min; dayAcc.units += u; dayAcc.people.add(emp); add(dayAcc, measured, min, u, s); }
			if (d.isBefore(monthStart)) continue;
			for (Acc a : List.of(month, bySubtask.computeIfAbsent(sid, k -> new Acc()), byPerson.computeIfAbsent(emp + "/" + sid, k -> new Acc()))) {
				a.minutes += min;
				a.units += u;
				a.entries++;
				a.people.add(emp);
				add(a, measured, min, u, s);
			}
		}

		Set<Long> onLeave = new HashSet<>();
		if (!assigned.isEmpty()) {
			String people = assigned.stream().map(String::valueOf).collect(Collectors.joining(","));
			jdbc.queryForList("select distinct employee_id from leave_period where employee_id in (" + people + ") "
					+ "and from_date <= ? and to_date >= ? and returned_on is null", Long.class, today, today).forEach(onLeave::add);
		}
		long missing = assigned.stream().filter(e -> !workingToday.contains(e) && !onLeave.contains(e)).count();
		long idleWeek = assigned.stream().filter(e -> !workedThisWeek.contains(e) && !onLeave.contains(e)).count();

		// People below 90% of target this month (at least an hour of measured work).
		List<Star> people = new ArrayList<>();
		byPerson.forEach((k, a) -> {
			if (a.measuredMinutes < 60 || a.percent() == null) return;
			String[] p = k.split("/");
			Long emp = Long.valueOf(p[0]);
			Subtask s = subtasks.get(Long.valueOf(p[1]));
			people.add(new Star(emp, names.getOrDefault(emp, "Employee " + emp), s.getSubtaskName().trim(), a.rate(), a.percent(), hm(a.minutes)));
		});
		long below = people.stream().filter(p -> p.percent() < QaService.BELOW).map(Star::id).distinct().count();
		List<Star> stars = people.stream().sorted(Comparator.comparing(Star::percent).reversed()).limit(5).toList();
		List<Star> strugglers = people.stream().filter(p -> p.percent() < QaService.BELOW).sorted(Comparator.comparing(Star::percent)).limit(5).toList();

		List<Attention> attention = bySubtask.entrySet().stream().filter(e -> e.getValue().percent() != null && e.getValue().measuredMinutes >= 60)
				.map(e -> {
					Subtask s = subtasks.get(e.getKey());
					Acc a = e.getValue();
					return new Attention(s.getId(), s.getSubtaskName().trim(), projectOf.get(s.getId()), a.people.size(), a.rate(),
							s.getTargetProductivity(), a.percent(), hm(a.minutes));
				}).sorted(Comparator.comparing(Attention::percent)).limit(6).toList();

		Integer teamPct = month.percent();
		int days = (int) java.time.temporal.ChronoUnit.DAYS.between(monthStart, today) + 1;
		List<Kpi> kpis = new ArrayList<>();
		kpis.add(new Kpi("Working today", workingToday.size() + " / " + assigned.size(), hm(todayMinutes) + " logged so far",
				"fa-user-clock", "", assigned.isEmpty() ? null : (int) (workingToday.size() * 100 / assigned.size()), null));
		kpis.add(new Kpi("No entry yet today", String.valueOf(missing), "assigned, not on leave", "fa-user-xmark",
				missing == 0 ? "good" : "", null, null));
		kpis.add(new Kpi("On leave today", String.valueOf(onLeave.size()), "of " + assigned.size() + " assigned", "fa-umbrella-beach", "", null,
				"/supervisor/leave"));
		kpis.add(new Kpi("Time this month", hm(month.minutes), month.people.size() + " people · " + days + " days", "fa-clock", "", null, null));
		kpis.add(new Kpi("Units this month", String.format(Locale.ENGLISH, "%,d", month.units), "from " + entries(month) + " entries",
				"fa-cubes", "", null, null));
		kpis.add(new Kpi("Team vs target", teamPct == null ? "-" : teamPct + "%", "measured subtasks, this month", "fa-bullseye",
				tone(teamPct), teamPct == null ? null : Math.min(100, teamPct), "/supervisor/performance"));
		kpis.add(new Kpi("Below " + QaService.BELOW + "% of target", String.valueOf(below), "people this month", "fa-arrow-trend-down",
				below == 0 ? "good" : "bad", null, "/qa"));
		kpis.add(new Kpi("Idle 7 days", String.valueOf(idleWeek), "assigned, no entry this week", "fa-bed", idleWeek == 0 ? "good" : "warn",
				null, null));

		Map<String, Object> chart = new LinkedHashMap<>();
		DateTimeFormatter lab = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH);
		chart.put("labels", byDay.keySet().stream().map(d -> d.format(lab)).toList());
		chart.put("hours", byDay.values().stream().map(a -> Math.round(a.minutes / 6.0) / 10.0).toList());
		chart.put("people", byDay.values().stream().map(a -> a.people.size()).toList());
		chart.put("percent", byDay.values().stream().map(Acc::percent).toList());
		String chartJson;
		try {
			chartJson = json.writeValueAsString(chart);
		} catch (Exception e) {
			chartJson = "{}";
		}
		return new Dash(scopeLabel, day, kpis, attention, stars, strugglers, chartJson, subtasks.size(), projects.size(), false);
	}

	private static String entries(Acc a) {
		return String.format(Locale.ENGLISH, "%,d", a.entries);
	}

	private static void add(Acc a, boolean measured, long min, long u, Subtask s) {
		if (!measured) return;
		a.measuredMinutes += min;
		a.units_m += u;
		a.expected += min / 60.0 * s.getTargetProductivity();
	}
}
