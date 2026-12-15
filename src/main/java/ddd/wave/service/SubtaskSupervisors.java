package ddd.wave.service;

import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.ui.Model;

/**
 * Who supervises a subtask, and who may change that: admins, the project manager of one of its tasks, and the office
 * supervisor over it (an office supervisor of its office, or the overall supervisor). Plain project supervisors cannot.
 * Links are single rows in supervisor_subtask; the default supervisor's link is never touched.
 */
@Service
public class SubtaskSupervisors {

	@org.springframework.beans.factory.annotation.Autowired
	private WorkRights rights;

	public static final String DEFAULT_SUPERVISOR = "DddDefaultSupervisor";

	public record Person(long id, String name, String staffId, String office) {
	}

	private final JdbcTemplate jdbc;
	private final SupervisorScope scope;

	public SubtaskSupervisors(JdbcTemplate jdbc, SupervisorScope scope) {
		this.jdbc = jdbc;
		this.scope = scope;
	}

	private static boolean has(Authentication auth, String role) {
		return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role));
	}

	/** Admins, project managers and office supervisors (any office); project supervisors cannot. */
	public boolean mayManage(Authentication auth, Long subtaskId) {
		return auth != null && subtaskId != null && rights.mayOrganise(auth);
	}


	public List<Person> current(Long subtaskId) {
		return jdbc.query("select u.id, u.full_name, u.username, u.office from supervisor_subtask ss join user u on u.id = ss.supervisor_id "
				+ "where ss.subtask_id = ? and u.username <> ? and not u.archived order by u.full_name",
				(rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), subtaskId, DEFAULT_SUPERVISOR);
	}

	/** Active supervisors (role) not yet on the subtask. */
	public List<Person> candidates(Long subtaskId) {
		return jdbc.query("select distinct u.id, u.full_name, u.username, u.office from user u join user_roles ur on ur.user_id = u.id "
				+ "join role r on r.id = ur.role_id where r.name = 'ROLE_SUPERVISOR' and u.is_active and not u.archived and u.username <> ? "
				+ "and not exists (select 1 from supervisor_subtask ss where ss.subtask_id = ? and ss.supervisor_id = u.id) order by u.full_name",
				(rs, i) -> new Person(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)), DEFAULT_SUPERVISOR, subtaskId);
	}

	/** Puts what the "Supervisors" box needs on the page. */
	public void fill(Model model, Long subtaskId, Authentication auth) {
		boolean may = mayManage(auth, subtaskId);
		model.addAttribute("supManage", may);
		model.addAttribute("supCurrent", current(subtaskId));
		model.addAttribute("supCandidates", may ? candidates(subtaskId) : List.of());
	}

	/** Adds the people who hold the supervisor role; returns how many were added. */
	public int add(Long subtaskId, List<Long> ids) {
		int n = 0;
		for (Long id : new java.util.LinkedHashSet<>(ids)) {
			int one = jdbc.update("insert into supervisor_subtask (supervisor_id, subtask_id) select u.id, ? from user u where u.id = ? "
					+ "and u.is_active and not u.archived and exists (select 1 from user_roles ur join role r on r.id = ur.role_id "
					+ "where ur.user_id = u.id and r.name = 'ROLE_SUPERVISOR') "
					+ "and not exists (select 1 from supervisor_subtask x where x.subtask_id = ? and x.supervisor_id = u.id)", subtaskId, id, subtaskId);
			if (one > 0) inbox.supervising(id, subtaskId, true);
			n += one;
		}
		return n;
	}

	public int remove(Long subtaskId, Long supervisorId) {
		int n = jdbc.update("delete ss from supervisor_subtask ss join user u on u.id = ss.supervisor_id "
				+ "where ss.subtask_id = ? and ss.supervisor_id = ? and u.username <> ?", subtaskId, supervisorId, DEFAULT_SUPERVISOR);
		if (n > 0) inbox.supervising(supervisorId, subtaskId, false);
		return n;
	}

	@org.springframework.beans.factory.annotation.Autowired
	private Inbox inbox;

	public String nameOf(Long id) {
		List<Map<String, Object>> r = jdbc.queryForList("select full_name from user where id = ?", id);
		return r.isEmpty() ? "They" : String.valueOf(r.get(0).get("full_name"));
	}
}
