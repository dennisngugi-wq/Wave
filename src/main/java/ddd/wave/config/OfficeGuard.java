package ddd.wave.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import ddd.wave.service.OfficeScope;
import ddd.wave.service.SupervisorScope;
import ddd.wave.util.Office;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Office limits on links that name a record, so typing an address does not get around the lists.
 *
 * <p>An Admin with an office sees everything but changes only their own office's records. A Supervisor or Project Manager
 * with an office opens only their own projects, subtasks and people at that office. Accounts with no office, and records
 * with no office, are not limited.
 */
@Component
public class OfficeGuard implements HandlerInterceptor {

	private enum Kind {
		PROJECT, TASK, SUBTASK, PERSON, LOG, LEAVE
	}

	/** {@code write}: only a change is checked (an Admin may still read). Edit forms count as changes. */
	private record Rule(Pattern path, Kind kind, boolean postOnly) {
		static Rule of(Kind kind, String path) {
			return new Rule(Pattern.compile(path), kind, false);
		}

		static Rule post(Kind kind, String path) {
			return new Rule(Pattern.compile(path), kind, true);
		}
	}

	private static final List<Rule> ADMIN_CHANGES = List.of(
			Rule.of(Kind.PROJECT, "/admin/(?:edit-project|delete-project|archive-project|unarchive-project|clone-project)/(\\d+).*"),
			Rule.of(Kind.PROJECT, "/admin/project/(\\d+)/enabled"),
			Rule.of(Kind.TASK, "/admin/(?:edit-task|delete-task)/(\\d+).*"), Rule.of(Kind.TASK, "/admin/task/(\\d+)/enabled"),
			Rule.of(Kind.SUBTASK, "/admin/(?:edit-subtask|delete-subtask|delete-all-subtask-logs)/(\\d+).*"),
			Rule.of(Kind.SUBTASK, "/admin/subtask/(\\d+)/enabled"),
			Rule.post(Kind.SUBTASK, "/admin/(?:assign-supervisors|assign-employees)/(\\d+)"),
			Rule.post(Kind.PERSON, "/admin/employee-projects/(\\d+)/.*"),
			Rule.post(Kind.PROJECT, "/admin/employee-projects/\\d+/remove/(\\d+)"),
			Rule.of(Kind.PERSON, "/supervisor/(?:edit-employee|toggle-employee|reset-employee)/(\\d+)"),
			Rule.of(Kind.LOG, "/supervisor/(?:edit|delete)-productivity-log/(\\d+)"),
			Rule.post(Kind.LEAVE, "/supervisor/leave/(\\d+)/return"),
			Rule.post(Kind.SUBTASK, "/supervisor/subtask/(\\d+)/.*"),
			Rule.post(Kind.PERSON, "/admin/users/(\\d+)(?:/.*)?"));

	private static final List<Rule> NARROWED = List.of(
			Rule.of(Kind.PROJECT, "/project-page/(\\d+)(?:/.*)?"), Rule.of(Kind.TASK, "/project-manager/view-subtasks/(\\d+)"),
			Rule.of(Kind.SUBTASK, "/(?:project-manager|supervisor)/(?:view-subtask-employees|view-subtask-supervisors|view-employees|"
					+ "view-subtask-dashboard|view-subtask-dashboard-classic|pull-subtaskreport|pull-full-subtaskreport|"
					+ "request-subtaskreport|request-raw-subtaskreport|subtask)/(\\d+)(?:/.*)?"),
			Rule.of(Kind.PERSON, "/supervisor/(?:edit-employee|toggle-employee|reset-employee|view-productivity-logs)/(\\d+)"),
			Rule.of(Kind.PERSON, "/people/(\\d+)"), Rule.of(Kind.LOG, "/supervisor/(?:edit|delete)-productivity-log/(\\d+)"));

	private final OfficeScope offices;
	private final SupervisorScope supervisorScope;
	private final JdbcTemplate jdbc;

	public OfficeGuard(OfficeScope offices, SupervisorScope supervisorScope, JdbcTemplate jdbc) {
		this.offices = offices;
		this.supervisorScope = supervisorScope;
		this.jdbc = jdbc;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated()) return true;
		Office own = offices.limit(auth.getName());
		if (own == null) return true;
		boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
		String path = request.getRequestURI().substring(request.getContextPath().length());
		boolean post = "POST".equalsIgnoreCase(request.getMethod());

		boolean refused = false;
		for (Rule rule : admin ? ADMIN_CHANGES : NARROWED) {
			Matcher m = rule.path().matcher(path);
			if (!m.matches() || (rule.postOnly() && !post)) continue;
			long id = Long.parseLong(m.group(1));
			refused |= admin ? !changeable(rule.kind(), id, own) : !visible(rule.kind(), id, own, auth.getName());
		}
		if (admin && post) refused |= !formAllowed(path, request, own);
		if (!refused) return true;

		String why = admin ? "That belongs to another office. You can view it, but only change " + own + " records."
				: "That is outside your projects in " + own + ".";
		if (request.getHeader("X-Requested-With") != null || String.valueOf(request.getHeader("Accept")).startsWith("application/json")) {
			response.setStatus(HttpServletResponse.SC_FORBIDDEN);
			response.setContentType("application/json");
			response.getWriter().write("{\"error\":\"" + why + "\"}");
		} else {
			request.getSession().setAttribute("waveNotice", why);
			request.getSession().setAttribute("waveNoticeType", "error");
			response.sendRedirect(request.getContextPath() + "/dashboard");
		}
		return false;
	}

	/** Forms that name their record, or the office they put it in, in the body rather than the address. */
	private boolean formAllowed(String path, HttpServletRequest request, Office own) {
		if (path.equals("/admin/add-project") || path.equals("/admin/add-task") || path.equals("/admin/add-subtask")) {
			String office = request.getParameter("office");
			if (office != null && !office.isBlank() && !office.equals(own.name())) return false;
		}
		return switch (path) {
		case "/admin/add-project" -> all(request, "id", Kind.PROJECT, own);
		case "/admin/add-task" -> all(request, "id", Kind.TASK, own) && all(request, "projectId", Kind.PROJECT, own);
		case "/admin/add-subtask" -> all(request, "id", Kind.SUBTASK, own) && all(request, "taskId", Kind.TASK, own);
		case "/supervisor/leave/add" -> all(request, "employeeId", Kind.PERSON, own);
		default -> true;
		};
	}

	private boolean all(HttpServletRequest request, String name, Kind kind, Office own) {
		String[] values = request.getParameterValues(name);
		if (values == null) return true;
		for (String v : values) {
			if (v.matches("\\d{1,18}") && !changeable(kind, Long.parseLong(v), own)) return false;
		}
		return true;
	}

	/** The offices a record belongs to; empty when it has none. A task or subtask without one takes its project's. */
	private List<String> officesOf(Kind kind, long id) {
		String sql = switch (kind) {
		case PROJECT -> "select office from project where id = ?";
		case TASK -> "select coalesce(t.office, p.office) from task t left join task_project tp on tp.task_id = t.id "
				+ "left join project p on p.id = tp.project_id where t.id = ?";
		case SUBTASK -> "select coalesce(s.office, t.office, p.office) from subtask s left join task_subtask ts on ts.subtask_id = s.id "
				+ "left join task t on t.id = ts.task_id left join task_project tp on tp.task_id = t.id "
				+ "left join project p on p.id = tp.project_id where s.id = ?";
		case PERSON -> "select office from `user` where id = ?";
		case LOG -> "select u.office from productivity x join `user` u on u.id = x.employee_id where x.id = ?";
		case LEAVE -> "select u.office from leave_period x join `user` u on u.id = x.employee_id where x.id = ?";
		};
		List<String> found = new ArrayList<>(jdbc.queryForList(sql, String.class, id));
		found.removeIf(o -> o == null || o.isBlank());
		return found;
	}

	/** A record shared between offices changes them all, so it must belong to this office alone. */
	private boolean changeable(Kind kind, long id, Office own) {
		return officesOf(kind, id).stream().allMatch(own.name()::equals);
	}

	private boolean visible(Kind kind, long id, Office own, String username) {
		return switch (kind) {
		case PROJECT -> supervisorScope.officeProjects(username).contains(id);
		case TASK -> jdbc.queryForList("select project_id from task_project where task_id = ?", Long.class, id).stream()
				.anyMatch(supervisorScope.officeProjects(username)::contains)
				&& officesOf(Kind.TASK, id).contains(own.name());
		case SUBTASK -> supervisorScope.oversees(username, id);
		// Which people are theirs is the page's own check; here only the office.
		default -> officesOf(kind, id).stream().allMatch(own.name()::equals);
		};
	}
}
