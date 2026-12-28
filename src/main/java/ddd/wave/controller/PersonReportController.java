package ddd.wave.controller;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import ddd.wave.entity.Employee;
import ddd.wave.repo.EmployeeRepository;
import ddd.wave.repo.LeavePeriodRepository;
import ddd.wave.repo.QaNoteRepository;
import ddd.wave.service.SupervisorScope;

/** One person's work: this week, this month, a chosen period, or everything since their first entry. */
@Controller
public class PersonReportController {

	private final JdbcTemplate jdbc;
	private final EmployeeRepository employees;
	private final SupervisorScope scope;
	private final QaNoteRepository notes;
	private final LeavePeriodRepository leaves;

	public PersonReportController(JdbcTemplate jdbc, EmployeeRepository employees, SupervisorScope scope,
			QaNoteRepository notes, LeavePeriodRepository leaves) {
		this.jdbc = jdbc;
		this.employees = employees;
		this.scope = scope;
		this.notes = notes;
		this.leaves = leaves;
	}

	static boolean seesEveryone(Authentication a) {
		return a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_ADMIN")
				|| g.getAuthority().equals("ROLE_SUPERADMIN") || g.getAuthority().equals("ROLE_MANAGER"));
	}

	@org.springframework.beans.factory.annotation.Autowired
	private ddd.wave.service.OfficeScope officeScope;

	/** Admins and managers see everyone; a supervisor the people on the subtasks they oversee. */
	boolean maySee(Authentication auth, Employee e) {
		var own = officeScope.narrowed(auth.getName());
		if (!ddd.wave.service.OfficeScope.within(own, e)) return false;
		if (own != null && scope.projectPeople(auth.getName()).contains(e.getId())) return true;
		if (own == null && seesEveryone(auth)) return true;
		var mine = scope.subtasksOf(auth.getName()).stream().map(s -> s.getId()).collect(java.util.stream.Collectors.toSet());
		return e.getSubtasks().stream().anyMatch(s -> mine.contains(s.getId())
				&& s.getTasks().stream().anyMatch(t -> !ddd.wave.config.CompanyActivity.isSharedDowntimeTask(t.getTaskName())));
	}

	public record Day(LocalDate date, long minutes, long units, long entries, String work) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	public record Sub(String project, String subtask, String unit, int target, long days, long entries, long minutes, long units,
			String perHour, String ofTarget) {
		public String time() {
			return minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m";
		}
	}

	@GetMapping("/people/{id}")
	public String person(@PathVariable Long id, @RequestParam(required = false) String range,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, Authentication auth,
			Model model, RedirectAttributes ra) {
		Employee e = employees.findById(id).orElse(null);
		if (e == null || !maySee(auth, e)) {
			ra.addFlashAttribute("waveNotice", "That person is not in your team.");
			return "redirect:/supervisor/performance";
		}
		LocalDate today = LocalDate.now();
		LocalDate first = jdbc.queryForObject("select min(date) from productivity where employee_id = ?", LocalDate.class, id);
		String r = range == null ? "month" : range;
		LocalDate f = switch (r) {
		case "week" -> today.with(DayOfWeek.MONDAY);
		case "last-month" -> today.minusMonths(1).withDayOfMonth(1);
		case "all" -> first == null ? today : first;
		case "custom" -> from == null ? today.withDayOfMonth(1) : from;
		default -> today.withDayOfMonth(1);
		};
		LocalDate t = switch (r) {
		case "last-month" -> today.withDayOfMonth(1).minusDays(1);
		case "custom" -> to == null || to.isBefore(f) ? today : to;
		default -> today;
		};

		List<Day> days = new ArrayList<>();
		for (Map<String, Object> d : jdbc.queryForList("select x.date, count(*) n, coalesce(sum(x.duration),0) dur, "
				+ "coalesce(sum(x.units_completed),0) u, group_concat(distinct trim(s.subtask_name) order by s.subtask_name separator ', ') w "
				+ "from productivity x join subtask s on s.id = x.subtask_id where x.employee_id = ? and x.date between ? and ? "
				+ "group by x.date order by x.date desc", id, f, t)) {
			days.add(new Day(((java.sql.Date) d.get("date")).toLocalDate(), ((Number) d.get("dur")).longValue() / 60_000_000_000L,
					((Number) d.get("u")).longValue(), ((Number) d.get("n")).longValue(), String.valueOf(d.get("w"))));
		}
		List<Sub> subs = new ArrayList<>();
		long measuredMin = 0;
		double measuredUnits = 0, targetUnits = 0;
		for (Map<String, Object> d : jdbc.queryForList("select coalesce(concat(p.project_code, ' ', p.project_name), '-') proj, "
				+ "trim(s.subtask_name) sub, s.unit_type, s.target_productivity tgt, count(distinct x.date) days, count(*) n, "
				+ "coalesce(sum(x.duration),0) dur, coalesce(sum(x.units_completed),0) u from productivity x join subtask s on s.id = x.subtask_id "
				+ "left join project p on p.id = x.project_id where x.employee_id = ? and x.date between ? and ? "
				+ "group by proj, sub, s.unit_type, s.target_productivity order by dur desc", id, f, t)) {
			long m = ((Number) d.get("dur")).longValue() / 60_000_000_000L, u = ((Number) d.get("u")).longValue();
			int tgt = ((Number) d.get("tgt")).intValue();
			boolean measured = (!"HOURS".equals(String.valueOf(d.get("unit_type"))) || (u > 0 && tgt > 0)) && !ddd.wave.config.CompanyActivity.isLeave(String.valueOf(d.get("sub"))) && m > 0;
			double ph = measured ? u * 60.0 / m : 0;
			if (measured) {
				measuredMin += m;
				measuredUnits += u;
				if (tgt > 0) targetUnits += tgt * m / 60.0;
			}
			subs.add(new Sub(String.valueOf(d.get("proj")), String.valueOf(d.get("sub")), String.valueOf(d.get("unit_type")), tgt,
					((Number) d.get("days")).longValue(), ((Number) d.get("n")).longValue(), m, u,
					measured ? String.format("%.1f", ph) : "-", measured && tgt > 0 ? Math.round(ph * 100 / tgt) + "%" : "-"));
		}
		long minutes = days.stream().mapToLong(Day::minutes).sum();
		model.addAttribute("e", e);
		model.addAttribute("days", days);
		List<?> oldestFirst = new java.util.ArrayList<>(days);
		java.util.Collections.reverse(oldestFirst);
		model.addAttribute("daysOldestFirst", oldestFirst);
		model.addAttribute("subs", subs);
		model.addAttribute("range", r);
		model.addAttribute("from", f);
		model.addAttribute("to", t);
		model.addAttribute("firstDay", first);
		model.addAttribute("daysWorked", days.size());
		model.addAttribute("time", minutes / 60 + "h " + String.format("%02d", minutes % 60) + "m");
		model.addAttribute("avgDay", days.isEmpty() ? "-" : (minutes / days.size()) / 60 + "h " + String.format("%02d", (minutes / days.size()) % 60) + "m");
		model.addAttribute("units", days.stream().mapToLong(Day::units).sum());
		model.addAttribute("perHour", measuredMin > 0 ? String.format("%.1f", measuredUnits * 60 / measuredMin) : "-");
		model.addAttribute("ofTarget", targetUnits > 0 ? Math.round(measuredUnits * 100 / targetUnits) + "%" : "-");
		model.addAttribute("notes", notes.findAll().stream().filter(n -> n.getEmployeeId().equals(id))
				.sorted((a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt())).toList());
		model.addAttribute("leaves", leaves.findAll().stream().filter(l -> l.getEmployee().getId() == id)
				.sorted((a, b) -> b.getFromDate().compareTo(a.getFromDate())).limit(20).toList());
		model.addAttribute("onLeave", leaves.findAll().stream().anyMatch(l -> l.getEmployee().getId() == id && l.covers(today)));
		model.addAttribute("chartMax", days.stream().mapToLong(Day::minutes).max().orElse(1));
		return "person-report";
	}
}
