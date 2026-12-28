package ddd.wave.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import ddd.wave.config.CompanyActivity;

/**
 * The office(s) each person works in, for the Office column and filter on the people lists. A person's own office
 * (user.office) wins; otherwise it comes from the projects they are assigned to or lead, and of the work they are
 * linked to: subtasks for employees and supervisors, tasks for project managers. The shared downtime tasks belong to every project, so they are ignored.
 */
@Service
public class PeopleOffices {

	private final JdbcTemplate jdbc;

	public PeopleOffices(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** User id to its offices, sorted ("NBO", "PNH"). People with no office at all are left out. */
	public Map<Long, List<String>> all() {
		Map<Long, TreeSet<String>> by = new HashMap<>();
		String viaSubtask = " JOIN task_subtask ts ON ts.subtask_id = x.subtask_id JOIN task t ON t.id = ts.task_id"
				+ " JOIN task_project tp ON tp.task_id = t.id JOIN project p ON p.id = tp.project_id WHERE p.office IS NOT NULL";
		String sql = "SELECT x.employee_id AS uid, p.office, t.task_name FROM subtask_employee x" + viaSubtask
				+ " UNION SELECT x.supervisor_id, p.office, t.task_name FROM supervisor_subtask x" + viaSubtask
				+ " UNION SELECT x.project_manager_id, p.office, t.task_name FROM project_manager_task x"
				+ " JOIN task t ON t.id = x.task_id JOIN task_project tp ON tp.task_id = t.id JOIN project p ON p.id = tp.project_id"
				+ " WHERE p.office IS NOT NULL";
		jdbc.query("SELECT x.employee_id AS uid, p.office FROM project_assignment x JOIN project p ON p.id = x.project_id"
				+ " WHERE p.office IS NOT NULL UNION SELECT x.user_id, p.office FROM project_lead x"
				+ " JOIN project p ON p.id = x.project_id WHERE p.office IS NOT NULL",
				rs -> { by.computeIfAbsent(rs.getLong("uid"), k -> new TreeSet<>()).add(rs.getString("office")); });
		jdbc.query(sql, rs -> {
			if (CompanyActivity.isSharedDowntimeTask(rs.getString("task_name"))) return;
			by.computeIfAbsent(rs.getLong("uid"), k -> new TreeSet<>()).add(rs.getString("office"));
		});
		// An office set on the account itself is the answer.
		jdbc.query("SELECT id, office FROM user WHERE office IS NOT NULL AND office <> ''", rs -> {
			TreeSet<String> own = new TreeSet<>();
			own.add(rs.getString("office"));
			by.put(rs.getLong("id"), own);
		});
		Map<Long, List<String>> out = new HashMap<>();
		by.forEach((id, set) -> out.put(id, List.copyOf(set)));
		return out;
	}
}
