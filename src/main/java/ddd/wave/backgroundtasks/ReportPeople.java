package ddd.wave.backgroundtasks;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ddd.wave.entity.Employee;
import ddd.wave.entity.Productivity;
import ddd.wave.entity.Subtask;
import ddd.wave.repo.ProductivityRepository;

/**
 * Who belongs in a subtask report. People are assigned to projects and pick their own subtasks, so those who logged
 * time count as well as those linked to the subtask. "projects" limits the entries to what the requester may see;
 * null means every project.
 */
final class ReportPeople {

	private ReportPeople() {
	}

	static List<Employee> of(ProductivityRepository repo, Subtask subtask, LocalDate from, LocalDate to, Set<Long> projects) {
		Map<Long, Employee> people = new LinkedHashMap<>();
		subtask.getEmployees().forEach(e -> people.put((long) e.getId(), e));
		for (Employee e : repo.findWhoLogged(subtask.getId(), from, to)) {
			if (!people.containsKey((long) e.getId()) && !entries(repo, e, subtask, from, to, projects).isEmpty()) {
				people.put((long) e.getId(), e);
			}
		}
		return people.values().stream()
				.sorted(Comparator.comparing(Employee::getFullName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))).toList();
	}

	static List<Productivity> entries(ProductivityRepository repo, Employee employee, Subtask subtask, LocalDate from,
			LocalDate to, Set<Long> projects) {
		List<Productivity> found = new ArrayList<>(
				repo.findByEmployeeIdAndAffectedSubtaskIdAndDateBetween((long) employee.getId(), subtask.getId(), from, to));
		if (projects != null) found.removeIf(p -> p.getProjectId() != null && !projects.contains(p.getProjectId()));
		return found;
	}
}
