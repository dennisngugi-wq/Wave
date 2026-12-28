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
			List<Star> strugglers, String chartJson, long subtasks, long projects, boolean empty, Filter filter,
			Choices choices, String period, String trend) {
	}

	/** What the dashboard is narrowed to; empty fields mean everything, and no dates means this month. */
	public record Filter(Long project, String task, String office, Long person, LocalDate from, LocalDate to) {
		public boolean active() {
			return project != null || task != null || office != null || person != null || from != null || to != null;
		}
	}

	/** What can be picked: only what the person looks after. */
	public record Choices(Map<Long, String> projects, List<String> tasks, List<String> offices, Map<Long, String> people) {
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
	public Dash build(Authentication auth, Filter filter) {
		var layout = scope.layoutFor(auth);
		Filter f = new Filter(filter.project(), blank(filter.task()), blank(filter.office()), filter.person(), filter.from(), filter.to());
		LocalDate today = LocalDate.now();
		boolean dated = f.from() != null || f.to() != null;
		// the figures cover monthStart..end; the chart covers trendStart..end
		LocalDate end = f.to() == null || f.to().isAfter(today) ? today : f.to();
		LocalDate monthStart = f.from() == null ? end.withDayOfMonth(1) : f.from().isAfter(end) ? end : f.from();
		LocalDate trendStart = !dated ? end.minusDays(13) : monthStart.isBefore(end.minusDays(61)) ? end.minusDays(61) : monthStart;
		LocalDate from = monthStart.isBefore(trendStart) ? monthStart : trendStart;
		LocalDate last = today; // today's figures are always needed for "working today"
		String period = dated ? "in the period" : "this month";
		String trend = dated ? "From " + trendStart + " to " + end : "Last 14 days";

		Map<Long, Subtask> subtasks = new LinkedHashMap<>();
		Map<Long, String> projectOf = new HashMap<>();
		Set<Long> projects = new HashSet<>();
		Map<Long, String> projectChoices = new HashMap<>();
		Set<String> taskChoices = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER), officeChoices = new java.util.TreeSet<>();
		Map<Long, String> peopleChoices = new HashMap<>();
		Set<String> pairs = new HashSet<>(); // project/task in view
		for (Work w : layout.work()) {
			if (CompanyActivity.isSharedDowntimeTask(w.task().getTaskName())) continue;
			String task = String.valueOf(w.task().getTaskName()).trim();
			var office = w.task().officeOr(w.project());
			projectChoices.putIfAbsent(w.project().getId(), CompanyActivity.projectLabel(w.project()));
			taskChoices.add(task);
			if (office != null) officeChoices.add(office.name());
			w.subtask().getEmployees().stream().filter(e -> e.isActive() && !e.isArchived())
					.forEach(e -> peopleChoices.put(e.getId(), e.getFullName()));
			if (f.project() != null && !f.project().equals(w.project().getId())) continue;
			if (f.task() != null && !f.task().equalsIgnoreCase(task)) continue;
			if (f.office() != null && (office == null || !f.office().equals(office.name()))) continue;
			pairs.add(w.project().getId() + "/" + w.task().getId());
			subtasks.putIfAbsent(w.subtask().getId(), w.subtask());
			projectOf.putIfAbsent(w.subtask().getId(), CompanyActivity.projectLabel(w.project()));
			projects.add(w.project().getId());
		}
		Set<Long> assigned = new HashSet<>();
		Map<Long, String> names = new HashMap<>(peopleChoices);
		// people put on a whole project count for it too
		jdbc.query("select distinct pa.project_id, u.id, u.full_name from project_assignment pa join `user` u on u.id = pa.employee_id "
				+ "where u.is_active = 1 and u.archived = 0", rs -> {
					if (!projectChoices.containsKey(rs.getLong(1))) return;
					peopleChoices.put(rs.getLong(2), rs.getString(3));
					names.put(rs.getLong(2), rs.getString(3));
					if (projects.contains(rs.getLong(1))) assigned.add(rs.getLong(2));
				});
		// subtasks are shared between projects, so their people only count when the view is not narrowed to some
		if (f.project() == null && f.task() == null && f.office() == null) {
			for (Subtask s : subtasks.values()) {
				s.getEmployees().stream().filter(e -> e.isActive() && !e.isArchived()).forEach(e -> assigned.add(e.getId()));
			}
		}
		Choices choices = new Choices(sorted(projectChoices), List.copyOf(taskChoices), List.copyOf(officeChoices), sorted(peopleChoices));

		String scopeLabel = layout.scopeLabel();
		String day = today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH));
		if (subtasks.isEmpty()) {
			return new Dash(scopeLabel, day, List.of(), List.of(), List.of(), List.of(), "{}", 0, 0, true, f, choices, period, trend);
		}

		String in = subtasks.keySet().stream().map(String::valueOf).collect(Collectors.joining(","));
		var rows = jdbc.queryForList("select employee_id e, subtask_id s, date d, coalesce(duration,0) dur, coalesce(units_completed,0) u, "
				+ "project_id p, affected_task_id t from productivity where subtask_id in (" + in + ") and date between ? and ?", from, last);
		rows.removeIf(r -> !pairs.contains(r.get("p") + "/" + r.get("t")));
		// when narrowed, whoever logged time on it counts as one of its people
		if (f.project() != null || f.task() != null || f.office() != null) {
			rows.forEach(r -> assigned.add(((Number) r.get("e")).longValue()));
		}
		if (f.person() != null) {
			rows.removeIf(r -> ((Number) r.get("e")).longValue() != f.person());
			assigned.clear();
			assigned.add(f.person());
		}

		Set<Long> workingToday = new HashSet<>(), workedThisWeek = new HashSet<>();
		long todayMinutes = 0;
		Acc month = new Acc();
		Map<Long, Acc> bySubtask = new HashMap<>();
		Map<String, Acc> byPerson = new HashMap<>(); // employee/subtask
		Map<LocalDate, Acc> byDay = new LinkedHashMap<>();
		for (LocalDate d = trendStart; !d.isAfter(end); d = d.plusDays(1)) byDay.put(d, new Acc());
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
			if (d.isBefore(monthStart) || d.isAfter(end)) continue;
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
		int days = (int) java.time.temporal.ChronoUnit.DAYS.between(monthStart, end) + 1;
		List<Kpi> kpis = new ArrayList<>();
		kpis.add(new Kpi("Working today", workingToday.size() + " / " + assigned.size(), hm(todayMinutes) + " logged so far",
				"fa-user-clock", "", assigned.isEmpty() ? null : (int) (workingToday.size() * 100 / assigned.size()), null));
		kpis.add(new Kpi("No entry yet today", String.valueOf(missing), "assigned, not on leave", "fa-user-xmark",
				missing == 0 ? "good" : "", null, null));
		kpis.add(new Kpi("On leave today", String.valueOf(onLeave.size()), "of " + assigned.size() + " assigned", "fa-umbrella-beach", "", null,
				"/supervisor/leave"));
		kpis.add(new Kpi("Time " + period, hm(month.minutes), month.people.size() + " people · " + days + " days", "fa-clock", "", null, null));
		kpis.add(new Kpi("Units " + period, String.format(Locale.ENGLISH, "%,d", month.units), "from " + entries(month) + " entries",
				"fa-cubes", "", null, null));
		kpis.add(new Kpi("Team vs target", teamPct == null ? "-" : teamPct + "%", "measured subtasks, " + period, "fa-bullseye",
				tone(teamPct), teamPct == null ? null : Math.min(100, teamPct), "/supervisor/performance"));
		kpis.add(new Kpi("Below " + QaService.BELOW + "% of target", String.valueOf(below), "people " + period, "fa-arrow-trend-down",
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
		return new Dash(scopeLabel, day, kpis, attention, stars, strugglers, chartJson, subtasks.size(), projects.size(), false, f, choices,
				period, trend);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private static Map<Long, String> sorted(Map<Long, String> m) {
		Map<Long, String> out = new LinkedHashMap<>();
		m.entrySet().stream().sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
				.forEach(e -> out.put(e.getKey(), e.getValue()));
		return out;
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
