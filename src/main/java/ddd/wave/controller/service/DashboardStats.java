package ddd.wave.controller.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** Figures and business findings shown on the admin and super admin dashboards. */
@Service
public class DashboardStats {

	@PersistenceContext
	private EntityManager em;

	private long count(String jpql) {
		return em.createQuery(jpql, Long.class).getSingleResult();
	}

	private static final int SHOWN = 4;

	/** One finding: how many records have the problem, a few of their names, and where to fix it. */
	private void issue(List<Map<String, Object>> list, String area, String title, String link, String jpql,
			Object... params) {
		var query = em.createQuery(jpql, String.class);
		for (int i = 0; i < params.length; i += 2) query.setParameter((String) params[i], params[i + 1]);
		List<String> names = query.getResultList();
		if (names.isEmpty()) return;
		String sample = String.join(", ", names.subList(0, Math.min(SHOWN, names.size())))
				+ (names.size() > SHOWN ? " and " + (names.size() - SHOWN) + " more" : "");
		list.add(Map.of("area", area, "title", title, "link", link, "count", names.size(), "sample", sample));
	}

	private List<Map<String, Object>> issues() {
		List<Map<String, Object>> list = new ArrayList<>();
		LocalDate since = LocalDate.now().minusDays(7);
		issue(list, "Clients", "Active clients with no active project", "/admin/view-clients",
				"select c.clientName from Client c where c.archived = false and not exists "
						+ "(select p.id from Project p where p.client = c and p.archived = false) order by c.clientName");
		issue(list, "Projects", "Projects with no task", "/admin/view-all-projects",
				"select p.projectName from Project p where p.archived = false and p.tasks is empty order by p.projectName");
		issue(list, "Projects", "Projects with no time logged in the last 7 days", "/admin/view-all-projects",
				"select p.projectName from Project p where p.archived = false and not exists "
						+ "(select e.id from Productivity e where e.projectId = p.id and e.date >= :since) order by p.projectName",
				"since", since);
		issue(list, "Projects", "Tasks with no project manager", "/admin/view-all-tasks",
				"select t.taskName from Task t where t.managers is empty order by t.taskName");
		issue(list, "Projects", "Subtasks with no supervisor", "/admin/view-all-subtasks",
				"select s.subtaskName from Subtask s where s.supervisors is empty order by s.subtaskName");
		issue(list, "Projects", "Subtasks with no productivity target", "/admin/view-all-subtasks",
				"select s.subtaskName from Subtask s where s.targetProductivity <= 0 order by s.subtaskName");
		issue(list, "Employees", "Employees not assigned to any project or task", "/admin/view-all-employees",
				"select e.fullName from Employee e where e.isActive = true and e.subtasks is empty and not exists (select a.id from ProjectAssignment a where a.employeeId = e.id) order by e.fullName");
		issue(list, "Employees", "Assigned employees with no entry in the last 7 days", "/admin/view-all-employees",
				"select e.fullName from Employee e where e.isActive = true and e.subtasks is not empty and not exists "
						+ "(select x.id from Productivity x where x.employee = e and x.date >= :since) order by e.fullName",
				"since", since);
		issue(list, "Employees", "Disabled employee accounts", "/admin/view-all-employees",
				"select e.fullName from Employee e where e.isActive = false order by e.fullName");
		issue(list, "Roles", "Supervisors with no subtask to look after", "/admin/view-supervisors",
				"select s.fullName from Supervisor s where s.isActive = true and s.subtasks is empty order by s.fullName");
		issue(list, "Roles", "Disabled supervisor accounts", "/admin/view-supervisors",
				"select s.fullName from Supervisor s where s.isActive = false order by s.fullName");
		issue(list, "Roles", "Disabled project manager accounts", "/admin/view-project-managers",
				"select m.fullName from ProjectManager m where m.isActive = false order by m.fullName");
		return list;
	}

	/**
	 * Output against target for the last 14 days. A subtask's target is units per hour, so what was expected
	 * is hours logged times the target; subtasks without a target are left out.
	 */
	private void performance(Model model) {
		LocalDate from = LocalDate.now().minusDays(13);
		Map<String, double[]> bySubtask = new java.util.HashMap<>(); // units, hours, target per hour
		double units = 0, expected = 0;
		for (Object[] r : em.createQuery("select concat(p.projectName, ' \u00b7 ', s.subtaskName), p.unitsCompleted, "
				+ "p.duration, s.targetProductivity from Productivity p join p.subtask s "
				+ "where p.date >= :from and s.targetProductivity > 0 and (s.unitType <> ddd.wave.util.UnitType.HOURS or p.unitsCompleted > 0) "
				+ "and trim(s.subtaskName) <> 'Leave Days'", Object[].class)
				.setParameter("from", from).getResultList()) {
			if (r[2] == null) continue;
			double hours = ((java.time.Duration) r[2]).toMinutes() / 60.0;
			if (hours <= 0) continue;
			int done = ((Number) r[1]).intValue(), target = ((Number) r[3]).intValue();
			double[] t = bySubtask.computeIfAbsent(String.valueOf(r[0]), k -> new double[] { 0, 0, target });
			t[0] += done;
			t[1] += hours;
			units += done;
			expected += hours * target;
		}
		List<Map<String, Object>> rows = bySubtask.entrySet().stream().map(e -> {
			double[] t = e.getValue();
			long percent = Math.round(t[0] * 100 / (t[1] * t[2]));
			return Map.<String, Object>of("name", e.getKey(), "units", (long) t[0],
					"rate", Math.round(t[0] * 10 / t[1]) / 10.0, "target", (long) t[2], "percent", percent);
		}).sorted(java.util.Comparator.comparingLong(m -> (Long) m.get("percent"))).toList();
		model.addAttribute("performance", rows.subList(0, Math.min(8, rows.size())));
		model.addAttribute("belowTarget", rows.stream().filter(m -> (Long) m.get("percent") < 100).count());
		model.addAttribute("measured", rows.size());
		model.addAttribute("achieved", expected == 0 ? null : Math.round(units * 100 / expected));
	}

	@Transactional(readOnly = true)
	public void addTo(Model model) {
		model.addAttribute("clientCount", count("select count(c) from Client c where c.archived = false"));
		model.addAttribute("archivedClients", count("select count(c) from Client c where c.archived = true"));
		model.addAttribute("projectCount", count("select count(p) from Project p where p.archived = false"));
		model.addAttribute("archivedProjects", count("select count(p) from Project p where p.archived = true"));
		model.addAttribute("subtaskCount", count("select count(s) from Subtask s"));
		model.addAttribute("employeeCount", count("select count(e) from Employee e where e.archived = false"));
		model.addAttribute("disabledEmployees", count("select count(e) from Employee e where e.isActive = false"));
		model.addAttribute("supervisorCount", count("select count(s) from Supervisor s"));
		model.addAttribute("managerCount", count("select count(m) from ProjectManager m"));

		model.addAttribute("issues", issues());

		List<Object[]> offices = em.createQuery(
				"select p.office, count(p) from Project p where p.archived = false group by p.office order by count(p) desc",
				Object[].class).getResultList();
		long top = offices.stream().mapToLong(o -> (Long) o[1]).max().orElse(1);
		List<Map<String, Object>> byOffice = new ArrayList<>();
		for (Object[] o : offices) {
			byOffice.add(Map.of("label", String.valueOf(o[0]), "value", String.valueOf(o[1]),
					"percent", (Long) o[1] * 100 / Math.max(1, top)));
		}
		model.addAttribute("byOffice", byOffice);

		java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH);
		List<Map<String, Object>> recent = new ArrayList<>();
		for (Object[] r : em.createQuery(
				"select p.employee.fullName, p.projectName, p.date, p.duration from Productivity p order by p.date desc, p.id desc",
				Object[].class).setMaxResults(6).getResultList()) {
			long minutes = r[3] == null ? 0 : ((java.time.Duration) r[3]).toMinutes();
			recent.add(Map.of("who", String.valueOf(r[0]), "project", r[1] == null ? "" : r[1].toString(),
					"date", r[2] == null ? "" : ((LocalDate) r[2]).format(when),
					"time", (minutes / 60) + "h " + (minutes % 60) + "m"));
		}
		model.addAttribute("recent", recent);

		performance(model);

		// ring chart: share of active projects per office
		String[] colours = { "#304675", "#698ea3", "#ab2b2b", "#f29d0b", "#0f9060", "#94a3b8" };
		long projects = offices.stream().mapToLong(o -> (Long) o[1]).sum(), done = 0;
		StringBuilder ring = new StringBuilder();
		List<Map<String, Object>> slices = new ArrayList<>();
		for (int i = 0; i < offices.size(); i++) {
			long n = (Long) offices.get(i)[1];
			String colour = colours[i % colours.length];
			ring.append(ring.length() == 0 ? "" : ", ").append(colour).append(' ')
					.append(done * 360 / Math.max(1, projects)).append("deg ")
					.append((done + n) * 360 / Math.max(1, projects)).append("deg");
			done += n;
			slices.add(Map.of("label", String.valueOf(offices.get(i)[0]), "value", n, "colour", colour));
		}
		model.addAttribute("officeRing", ring.length() == 0 ? "#e9edf3 0deg 360deg" : ring.toString());
		model.addAttribute("slices", slices);
		model.addAttribute("projectTotal", projects);

		// people by role, archived accounts left out
		Object[][] roles = { { "Employees", "Employee", "/admin/view-all-employees" },
				{ "Supervisors", "Supervisor", "/admin/view-supervisors" },
				{ "Project managers", "ProjectManager", "/admin/view-project-managers" },
				{ "Solutions managers", "SolutionsManager", "/admin/view-solutions-managers" } };
		long[] counts = new long[roles.length];
		for (int i = 0; i < roles.length; i++)
			counts[i] = count("select count(u) from " + roles[i][1] + " u where u.archived = false");
		long most = Math.max(1, java.util.Arrays.stream(counts).max().orElse(1));
		List<Map<String, Object>> people = new ArrayList<>();
		for (int i = 0; i < roles.length; i++) {
			people.add(Map.of("label", roles[i][0], "value", counts[i], "link", roles[i][2],
					"percent", Math.max(counts[i] > 0 ? 3 : 0, counts[i] * 100 / most)));
		}
		model.addAttribute("people", people);
	}
}
