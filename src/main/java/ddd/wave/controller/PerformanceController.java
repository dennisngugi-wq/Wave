package ddd.wave.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import ddd.wave.config.CompanyActivity;
import ddd.wave.entity.Project;
import ddd.wave.service.ReportScope;
import ddd.wave.service.SupervisorScope.Work;

/** How each project performs (or each subtask of one project), for what the viewer oversees. */
@Controller
public class PerformanceController {

	private final ReportScope scope;
	private final JdbcTemplate jdbc;

	public PerformanceController(ReportScope scope, JdbcTemplate jdbc) {
		this.scope = scope;
		this.jdbc = jdbc;
	}

	/** One line: a project (or a subtask) and how it did. */
	public record Line(Long id, String name, String office, int subtasks, long assigned, long working, long entries,
			long minutes, long units, String perHour, Integer ofTarget, long belowTarget) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	public record Person(Long id, String name, String staffId, long entries, long minutes, long units, String perHour,
			Integer ofTarget) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	private static final class Acc {
		long entries, minutes, units, belowTarget;
		long measuredMinutes, targetMinutes; // weighted % of target
		double targetUnits;
		java.util.Set<Long> working = new java.util.HashSet<>(), assigned = new java.util.HashSet<>();
		java.util.Set<Long> subtasks = new java.util.HashSet<>();

		Line line(Long id, String name, String office) {
			Integer of = targetUnits > 0 ? (int) Math.round(units_measured * 100 / targetUnits) : null;
			return new Line(id, name, office, subtasks.size(), assigned.size(), working.size(), entries, minutes, units,
					measuredMinutes > 0 ? String.format("%.1f", units_measured * 60.0 / measuredMinutes) : "-", of, belowTarget);
		}

		double units_measured;
	}

	@GetMapping("/supervisor/performance")
	public String page(@RequestParam(required = false) String range, @RequestParam(required = false) String office,
			@RequestParam(required = false) Long project, Authentication auth, Model model) {
		var layout = scope.layoutFor(auth);
		LocalDate today = LocalDate.now();
		String r = range == null ? "month" : range;
		LocalDate from = switch (r) {
		case "today" -> today;
		case "week" -> today.with(DayOfWeek.MONDAY);
		case "last-month" -> today.minusMonths(1).withDayOfMonth(1);
		case "quarter" -> today.minusMonths(2).withDayOfMonth(1);
		default -> today.withDayOfMonth(1);
		};
		LocalDate to = "last-month".equals(r) ? today.withDayOfMonth(1).minusDays(1) : today;

		List<Work> work = layout.work().stream().filter(w -> !CompanyActivity.isSharedDowntimeTask(w.task().getTaskName())).toList();
		TreeSet<String> offices = new TreeSet<>();
		work.forEach(w -> { var o = w.task().officeOr(w.project()); offices.add(o == null ? "OTHER" : o.name()); });
		if (office != null && !office.isBlank()) {
			work = work.stream().filter(w -> { var o = w.task().officeOr(w.project()); return office.equals(o == null ? "OTHER" : o.name()); }).toList();
		}
		Map<Long, Project> projects = new LinkedHashMap<>();
		work.stream().map(Work::project).sorted(Comparator.comparing(p -> String.valueOf(p.getProjectCode())))
				.forEach(p -> projects.putIfAbsent(p.getId(), p));
		if (project != null && !projects.containsKey(project)) project = null;

		// Per project+subtask+person in the period.
		var data = jdbc.queryForList("select project_id, subtask_id, employee_id, count(*) n, coalesce(sum(duration),0) dur, "
				+ "coalesce(sum(units_completed),0) u from productivity where date between ? and ? group by project_id, subtask_id, employee_id",
				from, to);
		Map<String, List<Map<String, Object>>> byPair = new HashMap<>();
		data.forEach(d -> byPair.computeIfAbsent(d.get("project_id") + "/" + d.get("subtask_id"), k -> new ArrayList<>()).add(d));

		Map<Long, Acc> acc = new LinkedHashMap<>();
		Map<Long, String> names = new LinkedHashMap<>(), officeOf = new HashMap<>();
		for (Work w : work) {
			if (project != null && !w.project().getId().equals(project)) continue;
			Long key = project == null ? w.project().getId() : w.subtask().getId();
			names.putIfAbsent(key, project == null ? CompanyActivity.projectLabel(w.project())
					: w.task().getTaskName() + " > " + w.subtask().getSubtaskName().trim());
			var o = w.task().officeOr(w.project());
			officeOf.putIfAbsent(key, o == null ? "OTHER" : o.name());
			Acc a = acc.computeIfAbsent(key, k -> new Acc());
			if (!a.subtasks.add(w.subtask().getId()) && project == null) continue; // same subtask twice in a project
			w.subtask().getEmployees().stream().filter(e -> e.isActive() && !e.isArchived()).forEach(e -> a.assigned.add(e.getId()));
			boolean measured = w.subtask().isMeasured();
			int target = w.subtask().getTargetProductivity();
			for (var d : byPair.getOrDefault(w.project().getId() + "/" + w.subtask().getId(), List.of())) {
				long m = ((Number) d.get("dur")).longValue() / 60_000_000_000L, u = ((Number) d.get("u")).longValue();
				a.entries += ((Number) d.get("n")).longValue();
				a.minutes += m;
				a.units += u;
				a.working.add(((Number) d.get("employee_id")).longValue());
				if ((measured || w.subtask().isMeasured(u)) && m > 0) {
					a.measuredMinutes += m;
					a.units_measured += u;
					if (target > 0) {
						a.targetUnits += target * m / 60.0;
						if (u * 60.0 / m < target) a.belowTarget++;
					}
				}
			}
		}
		// One project: everyone who worked on it, best first.
		List<Person> people = new ArrayList<>();
		if (project != null) {
			Map<Long, long[]> per = new LinkedHashMap<>(); // minutes, units, measuredMinutes, entries
			Map<Long, double[]> tgt = new HashMap<>(); // measuredUnits, targetUnits
			for (Work w : work) {
				if (!w.project().getId().equals(project)) continue;
				boolean measured = w.subtask().isMeasured();
				int target = w.subtask().getTargetProductivity();
				for (var d : byPair.getOrDefault(project + "/" + w.subtask().getId(), List.of())) {
					long eid = ((Number) d.get("employee_id")).longValue();
					long m = ((Number) d.get("dur")).longValue() / 60_000_000_000L, u = ((Number) d.get("u")).longValue();
					long[] a = per.computeIfAbsent(eid, k -> new long[4]);
					a[0] += m; a[1] += u; a[3] += ((Number) d.get("n")).longValue();
					if ((measured || w.subtask().isMeasured(u)) && m > 0) {
						a[2] += m;
						double[] t = tgt.computeIfAbsent(eid, k -> new double[2]);
						t[0] += u;
						if (target > 0) t[1] += target * m / 60.0;
					}
				}
			}
			if (!per.isEmpty()) {
				String in = per.keySet().stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
				Map<Long, String[]> who = new HashMap<>();
				jdbc.queryForList("select id, full_name, username from user where id in (" + in + ")").forEach(u -> who.put(
						((Number) u.get("id")).longValue(), new String[] { String.valueOf(u.get("full_name")), String.valueOf(u.get("username")) }));
				per.forEach((eid, a) -> {
					double[] t = tgt.getOrDefault(eid, new double[2]);
					String[] w = who.getOrDefault(eid, new String[] { "?", "" });
					people.add(new Person(eid, w[0], w[1], a[3], a[0], a[1], a[2] > 0 ? String.format("%.1f", t[0] * 60 / a[2]) : "-",
							t[1] > 0 ? (int) Math.round(t[0] * 100 / t[1]) : null));
				});
				people.sort(Comparator.comparing((Person p) -> p.ofTarget() == null ? -1 : p.ofTarget()).reversed()
						.thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER));
			}
		}
		model.addAttribute("people", people);

		List<Line> lines = new ArrayList<>();
		acc.forEach((k, a) -> lines.add(a.line(k, names.get(k), officeOf.get(k))));
		Acc all = new Acc();
		acc.values().forEach(a -> {
			all.entries += a.entries; all.minutes += a.minutes; all.units += a.units; all.measuredMinutes += a.measuredMinutes;
			all.units_measured += a.units_measured; all.targetUnits += a.targetUnits; all.belowTarget += a.belowTarget;
			all.working.addAll(a.working); all.assigned.addAll(a.assigned); all.subtasks.addAll(a.subtasks);
		});

		model.addAttribute("lines", lines);
		model.addAttribute("total", all.line(0L, "All", ""));
		model.addAttribute("projects", projects.values());
		model.addAttribute("offices", offices);
		model.addAttribute("office", office == null ? "" : office);
		model.addAttribute("project", project);
		model.addAttribute("projectName", project == null ? null : CompanyActivity.projectLabel(projects.get(project)));
		model.addAttribute("range", r);
		model.addAttribute("from", from);
		model.addAttribute("to", to);
		model.addAttribute("scopeLabel", layout.scopeLabel());
		return "supervisor-performance";
	}
}
