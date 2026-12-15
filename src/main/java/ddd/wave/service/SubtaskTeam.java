package ddd.wave.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.LiveSessionRepository;
import ddd.wave.repo.ProductivityRepository;

/** The people on one subtask and how each of them is doing on it over a chosen period. */
@Component
public class SubtaskTeam {

	@Autowired
	private ProductivityRepository entries;
	@Autowired
	private LiveSessionRepository live;

	public record Member(Long id, String staffId, String name, boolean assigned, boolean workingNow, int count,
			String hours, long units, String rate, String result, String lastEntry) {
	}

	public void fill(Model model, Subtask subtask, String range) {
		String period = "today".equals(range) || "week".equals(range) || "all".equals(range) ? range : "month";
		LocalDate today = LocalDate.now();
		LocalDate from = switch (period) {
			case "today" -> today;
			case "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
			case "month" -> today.withDayOfMonth(1);
			default -> LocalDate.of(2000, 1, 1);
		};

		Map<Long, List<Productivity>> done = entries.findBySubtaskIdAndDateBetween(subtask.getId(), from, today.plusDays(1))
				.stream().collect(Collectors.groupingBy(p -> p.getEmployee().getId()));

		// Everyone assigned, plus anyone who recorded work here and has since been moved off.
		Map<Long, Employee> people = new LinkedHashMap<>();
		subtask.getEmployees().stream().filter(e -> !e.isArchived()).forEach(e -> people.put(e.getId(), e));
		var assigned = new java.util.HashSet<>(people.keySet());
		done.values().forEach(list -> people.putIfAbsent(list.get(0).getEmployee().getId(), list.get(0).getEmployee()));

		int subtaskTarget = subtask.getTargetProductivity();
		long soon = System.currentTimeMillis() - 5 * 60 * 1000;
		List<Member> members = new ArrayList<>();
		long allMinutes = 0;
		long allUnits = 0;
		for (Employee e : people.values()) {
			List<Productivity> mine = done.getOrDefault(e.getId(), List.of());
			long minutes = ProductivityLogView.workedMinutes(mine);
			long units = mine.stream().mapToLong(Productivity::getUnitsCompleted).sum();
			double rate = minutes == 0 ? 0 : units * 60.0 / minutes;
			int target = subtask.isMeasured(units) ? subtaskTarget : 0; // leave, downtime and hours-only time: no target
			allMinutes += minutes;
			allUnits += units;
			boolean now = live.findById(e.getId())
					.map(s -> subtask.getId().equals(s.getSubtaskId()) && s.getLastSeen() > soon).orElse(false);
			String result = minutes == 0 ? "No entries" : target <= 0 ? "-" : rate >= target ? "On target" : "Below target";
			members.add(new Member(e.getId(), e.getUsername(), e.getFullName(), assigned.contains(e.getId()), now,
					mine.size(), ProductivityLogView.hm(minutes), units,
					minutes == 0 ? "-" : String.format("%.2f", rate), result,
					mine.stream().map(Productivity::getDate).max(Comparator.naturalOrder()).map(LocalDate::toString)
							.orElse("-")));
		}
		members.sort(Comparator.comparing(Member::name, String.CASE_INSENSITIVE_ORDER));

		model.addAttribute("team", members);
		model.addAttribute("teamPeriod", period);
		model.addAttribute("teamFrom", "all".equals(period) ? "" : from.toString());
		model.addAttribute("teamAssigned", assigned.size());
		model.addAttribute("teamHours", ProductivityLogView.hm(allMinutes));
		model.addAttribute("teamUnits", allUnits);
		model.addAttribute("teamRate", allMinutes == 0 ? "-" : String.format("%.2f", allUnits * 60.0 / allMinutes));
		model.addAttribute("teamSubtask", subtask);
	}
}
